package com.couzydrezz.user.controller;

import com.couzydrezz.security.AuthenticatedUser;
import com.couzydrezz.user.dto.AddressRequest;
import com.couzydrezz.user.dto.AddressResponse;
import com.couzydrezz.user.dto.SetDefaultAddressRequest;
import com.couzydrezz.user.service.UserAddressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Customer address book (Section 7.3); ownership is enforced server-side with 404. */
@RestController
@RequestMapping("/api/v1/account/addresses")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Account addresses", description = "Customer shipping and billing addresses")
public class AddressController {

    private final UserAddressService addressService;

    public AddressController(UserAddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping
    @Operation(summary = "List the caller's addresses")
    public List<AddressResponse> list(@AuthenticationPrincipal AuthenticatedUser principal) {
        return addressService.list(principal.userId());
    }

    @PostMapping
    @Operation(summary = "Add a Sri Lankan address")
    public ResponseEntity<AddressResponse> create(
            @AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody AddressRequest request) {
        AddressResponse created = addressService.create(principal.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/account/addresses/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one of the caller's addresses")
    public AddressResponse get(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable long id) {
        return addressService.get(principal.userId(), id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace one of the caller's addresses")
    public AddressResponse update(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable long id,
            @Valid @RequestBody AddressRequest request) {
        return addressService.update(principal.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete one of the caller's addresses; order snapshots are unaffected")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable long id) {
        addressService.delete(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/set-default")
    @Operation(summary = "Atomically make this address the default shipping or billing address")
    public AddressResponse setDefault(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable long id,
            @Valid @RequestBody SetDefaultAddressRequest request) {
        return addressService.setDefault(principal.userId(), id, request);
    }
}
