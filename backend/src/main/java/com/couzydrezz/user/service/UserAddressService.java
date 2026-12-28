package com.couzydrezz.user.service;

import com.couzydrezz.common.api.FieldViolation;
import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.user.api.AddressSnapshot;
import com.couzydrezz.user.api.UserAddressLookup;
import com.couzydrezz.user.dto.AddressRequest;
import com.couzydrezz.user.dto.AddressResponse;
import com.couzydrezz.user.dto.SetDefaultAddressRequest;
import com.couzydrezz.user.entity.AddressEntity;
import com.couzydrezz.user.repository.AddressRepository;
import com.couzydrezz.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer address book and default-address invariant (Sections 4.2 and 7.3).
 * Mutations lock the owning user row and keep exactly one default shipping and
 * one default billing address whenever the customer has at least one address.
 */
@Service
public class UserAddressService implements UserAddressLookup {

    private static final Map<String, List<String>> DISTRICTS_BY_PROVINCE = buildDistricts();

    private final AddressRepository addressRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public UserAddressService(AddressRepository addressRepository, UserRepository userRepository, Clock clock) {
        this.addressRepository = addressRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> list(long userId) {
        return addressRepository.findByUserIdOrderByIdAsc(userId).stream()
                .map(UserAddressService::toSnapshot)
                .map(AddressResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AddressResponse get(long userId, long addressId) {
        return AddressResponse.from(toSnapshot(requireOwned(userId, addressId)));
    }

    @Transactional
    public AddressResponse create(long userId, AddressRequest request) {
        lockUser(userId);
        NormalizedAddress normalized = validateAndNormalize(request);
        List<AddressEntity> existing = addressRepository.findByUserIdOrderByIdAsc(userId);
        boolean shippingDefault = existing.stream().noneMatch(AddressEntity::isDefaultShipping);
        boolean billingDefault = existing.stream().noneMatch(AddressEntity::isDefaultBilling);
        if (Boolean.TRUE.equals(request.isDefaultShipping())) {
            shippingDefault = true;
            existing.forEach(address -> address.setDefaultShipping(false));
        } else if (Boolean.FALSE.equals(request.isDefaultShipping())
                && existing.stream().anyMatch(AddressEntity::isDefaultShipping)) {
            shippingDefault = false;
        }
        if (Boolean.TRUE.equals(request.isDefaultBilling())) {
            billingDefault = true;
            existing.forEach(address -> address.setDefaultBilling(false));
        } else if (Boolean.FALSE.equals(request.isDefaultBilling())
                && existing.stream().anyMatch(AddressEntity::isDefaultBilling)) {
            billingDefault = false;
        }
        Instant now = clock.instant();
        AddressEntity address = new AddressEntity(
                userId,
                normalized.label(),
                normalized.recipientName(),
                normalized.phone(),
                normalized.line1(),
                normalized.line2(),
                normalized.province(),
                normalized.district(),
                normalized.city(),
                normalized.postalCode(),
                now);
        address.setDefaultShipping(shippingDefault);
        address.setDefaultBilling(billingDefault);
        for (AddressEntity other : existing) {
            other.touch(now);
        }
        AddressEntity saved = addressRepository.saveAndFlush(address);
        List<AddressEntity> all = new java.util.ArrayList<>(existing);
        all.add(saved);
        ensureDefaults(userId, all, now);
        return AddressResponse.from(toSnapshot(saved));
    }

    @Transactional
    public AddressResponse update(long userId, long addressId, AddressRequest request) {
        lockUser(userId);
        AddressEntity address = requireOwned(userId, addressId);
        NormalizedAddress normalized = validateAndNormalize(request);
        Instant now = clock.instant();
        address.setLabel(normalized.label());
        address.setRecipientName(normalized.recipientName());
        address.setPhone(normalized.phone());
        address.setLine1(normalized.line1());
        address.setLine2(normalized.line2());
        address.setProvince(normalized.province());
        address.setDistrict(normalized.district());
        address.setCity(normalized.city());
        address.setPostalCode(normalized.postalCode());
        address.touch(now);

        List<AddressEntity> all = addressRepository.findByUserIdOrderByIdAsc(userId);
        if (Boolean.TRUE.equals(request.isDefaultShipping())) {
            for (AddressEntity other : all) {
                other.setDefaultShipping(other.getId().equals(address.getId()));
            }
        } else if (Boolean.FALSE.equals(request.isDefaultShipping())) {
            if (address.isDefaultShipping() && all.size() > 1) {
                all.stream()
                        .filter(other -> !other.getId().equals(address.getId()))
                        .findFirst()
                        .ifPresent(other -> other.setDefaultShipping(true));
            }
            address.setDefaultShipping(false);
        }
        if (Boolean.TRUE.equals(request.isDefaultBilling())) {
            for (AddressEntity other : all) {
                other.setDefaultBilling(other.getId().equals(address.getId()));
            }
        } else if (Boolean.FALSE.equals(request.isDefaultBilling())) {
            if (address.isDefaultBilling() && all.size() > 1) {
                all.stream()
                        .filter(other -> !other.getId().equals(address.getId()))
                        .findFirst()
                        .ifPresent(other -> other.setDefaultBilling(true));
            }
            address.setDefaultBilling(false);
        }
        addressRepository.saveAndFlush(address);
        ensureDefaults(userId, all, now);
        return AddressResponse.from(toSnapshot(address));
    }

    @Transactional
    public void delete(long userId, long addressId) {
        lockUser(userId);
        AddressEntity address = requireOwned(userId, addressId);
        addressRepository.delete(address);
        addressRepository.flush();
        ensureDefaults(userId, List.of(), clock.instant());
    }

    @Transactional
    public AddressResponse setDefault(long userId, long addressId, SetDefaultAddressRequest request) {
        lockUser(userId);
        AddressEntity target = requireOwned(userId, addressId);
        List<AddressEntity> all = addressRepository.findByUserIdOrderByIdAsc(userId);
        String type = normalizeType(request.type());
        Instant now = clock.instant();
        for (AddressEntity address : all) {
            if ("SHIPPING".equals(type)) {
                address.setDefaultShipping(address.getId().equals(target.getId()));
            } else {
                address.setDefaultBilling(address.getId().equals(target.getId()));
            }
            if (!address.getId().equals(target.getId())) {
                address.touch(now);
            }
        }
        target.touch(now);
        addressRepository.saveAllAndFlush(all);
        return AddressResponse.from(toSnapshot(target));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AddressSnapshot> findAddressForUser(long userId, long addressId) {
        return addressRepository.findByIdAndUserId(addressId, userId).map(UserAddressService::toSnapshot);
    }

    private void lockUser(long userId) {
        userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> resourceNotFound("The requested resource does not exist."));
    }

    private AddressEntity requireOwned(long userId, long addressId) {
        return addressRepository
                .findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> resourceNotFound("The requested resource does not exist."));
    }

    private void ensureDefaults(long userId, List<AddressEntity> known, Instant now) {
        List<AddressEntity> all = known.isEmpty()
                ? addressRepository.findByUserIdOrderByIdAsc(userId)
                : known;
        if (all.isEmpty()) {
            return;
        }
        if (all.stream().noneMatch(AddressEntity::isDefaultShipping)) {
            AddressEntity first = all.get(0);
            first.setDefaultShipping(true);
            first.touch(now);
            addressRepository.save(first);
        }
        if (all.stream().noneMatch(AddressEntity::isDefaultBilling)) {
            AddressEntity first = all.get(0);
            first.setDefaultBilling(true);
            first.touch(now);
            addressRepository.save(first);
        }
        addressRepository.flush();
    }

    private static NormalizedAddress validateAndNormalize(AddressRequest request) {
        String province = canonicalProvince(request.province());
        String district = canonicalDistrict(province, request.district());
        String phone = normalizePhone(request.phone());
        String label = trimToNull(request.label());
        String line2 = trimToNull(request.line2());
        if (request.countryCode() != null && !request.countryCode().isBlank() && !"LK".equals(request.countryCode())) {
            throw validation("countryCode", "Country code must be LK; Sri Lanka is the only supported country.");
        }
        return new NormalizedAddress(
                label,
                requiredTrim(request.recipientName(), "recipientName"),
                phone,
                requiredTrim(request.line1(), "line1"),
                line2,
                province,
                district,
                requiredTrim(request.city(), "city"),
                requiredTrim(request.postalCode(), "postalCode"));
    }

    private static String canonicalProvince(String value) {
        String candidate = value == null ? "" : value.trim();
        for (String province : DISTRICTS_BY_PROVINCE.keySet()) {
            if (province.equalsIgnoreCase(candidate)) {
                return province;
            }
        }
        throw validation("province", "Province must be one of the nine Sri Lankan provinces.");
    }

    private static String canonicalDistrict(String province, String value) {
        String candidate = value == null ? "" : value.trim();
        for (String district : DISTRICTS_BY_PROVINCE.get(province)) {
            if (district.equalsIgnoreCase(candidate)) {
                return district;
            }
        }
        throw validation("district", "District must be one of the 25 Sri Lankan districts in the selected province.");
    }

    private static String normalizePhone(String phone) {
        String value = phone == null ? "" : phone.trim();
        if (value.matches("07\\d{8}")) {
            return "+94" + value.substring(1);
        }
        if (value.matches("\\+947\\d{8}")) {
            return value;
        }
        throw validation("phone", "Phone must be in 07XXXXXXXX or +947XXXXXXXX form.");
    }

    private static String normalizeType(String type) {
        String value = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!"SHIPPING".equals(value) && !"BILLING".equals(value)) {
            throw validation("type", "Type must be SHIPPING or BILLING.");
        }
        return value;
    }

    private static String requiredTrim(String value, String field) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw validation(field, "This field is required.");
        }
        return trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static AddressSnapshot toSnapshot(AddressEntity entity) {
        return new AddressSnapshot(
                entity.getId(),
                entity.getLabel(),
                entity.getRecipientName(),
                entity.getPhone(),
                entity.getLine1(),
                entity.getLine2(),
                entity.getProvince(),
                entity.getDistrict(),
                entity.getCity(),
                entity.getPostalCode(),
                entity.getCountryCode(),
                entity.isDefaultShipping(),
                entity.isDefaultBilling(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static Map<String, List<String>> buildDistricts() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("Western", List.of("Colombo", "Gampaha", "Kalutara"));
        map.put("Central", List.of("Kandy", "Matale", "Nuwara Eliya"));
        map.put("Southern", List.of("Galle", "Matara", "Hambantota"));
        map.put("Uva", List.of("Badulla", "Monaragala"));
        map.put("Sabaragamuwa", List.of("Ratnapura", "Kegalle"));
        map.put("North Western", List.of("Kurunegala", "Puttalam"));
        map.put("North Central", List.of("Anuradhapura", "Polonnaruwa"));
        map.put("Northern", List.of("Jaffna", "Kilinochchi", "Mannar", "Vavuniya", "Mullaitivu"));
        map.put("Eastern", List.of("Trincomalee", "Batticaloa", "Ampara"));
        return Map.copyOf(map);
    }

    private static ApiException validation(String field, String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more fields are invalid.",
                List.of(new FieldViolation(field, message)));
    }

    private static ApiException resourceNotFound(String detail) {
        return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Resource not found", detail);
    }

    private record NormalizedAddress(
            String label,
            String recipientName,
            String phone,
            String line1,
            String line2,
            String province,
            String district,
            String city,
            String postalCode) {}
}
