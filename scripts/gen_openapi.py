import json
from collections import OrderedDict

DOC = 'docs/openapi/couzy-drezz-openapi.json'

with open(DOC, encoding='utf-8') as fh:
    doc = json.load(fh, object_pairs_hook=OrderedDict)

doc['info']['description'] = (
    'Couzy Drezz API: Phase 1 identity and access, Phase 2 catalogue, media, '
    'admin catalogue and inventory, Phase 3 cart, addresses, checkout, orders '
    'and payments, and Phase 4A admin fulfilment, refunds, payment administration '
    'and scheduled payment/refund jobs against the fake gateway. Access tokens are '
    'sent as Authorization: Bearer; the refresh token lives only in the HttpOnly '
    'refresh_token cookie scoped to /api/v1/auth and is rotated on every use. '
    'Public media is served from the local-disk storage adapter at /api/v1/media/**; '
    'admin uploads accept JPEG, PNG or WebP up to 5 MB and store metadata-stripped '
    'bytes under server-generated keys. Orders price from the database, reserve stock '
    'atomically, require an Idempotency-Key when placing an order, retrying payment '
    'or requesting a refund, and let local/test profiles run a fake gateway whose '
    'notifications are signed and processed through POST /api/v1/webhooks/payments/{provider}. '
    'Phase 4A adds admin ship/deliver/cancel, full refunds with Admin/System origin '
    'records, payment monitoring with stuck/refund-pending flags and local-only fake '
    'gateway refund/status controls; real PayHere integration and email delivery are deferred.'
)

existing_tags = {tag['name']: tag for tag in doc['tags']}
for tag in [
    {'name': 'Catalog', 'description': 'Public category, filter and product catalogue'},
    {'name': 'Media', 'description': 'Public product image delivery'},
    {'name': 'Admin catalogue', 'description': 'Admin category, colour, size, product, variant and image management'},
    {'name': 'Admin inventory', 'description': 'Admin stock levels, adjustments and movement ledger'},
    {'name': 'Cart', 'description': 'Customer cart with server-recalculated pricing and stock'},
    {'name': 'Account addresses', 'description': 'Customer shipping and billing addresses'},
    {'name': 'Checkout', 'description': 'Server-priced checkout preview'},
    {'name': 'Orders', 'description': 'Place orders, view history and detail, retry payment and cancel'},
    {'name': 'Admin orders', 'description': 'Admin order queue, detail, shipment, delivery and cancellation'},
    {'name': 'Admin payments', 'description': 'Admin payment monitoring, detail and refund initiation'},
    {'name': 'Admin refunds', 'description': 'Admin refund list, detail, confirmation and cancellation'},
    {'name': 'Payments', 'description': 'Public payment capability configuration'},
    {'name': 'Fake gateway', 'description': 'Local/test payment simulator (active only for the fake adapter)'},
    {'name': 'Payment webhooks', 'description': 'Signature-verified, idempotent gateway notifications'},
]:
    if tag['name'] not in existing_tags:
        doc['tags'].append(tag)


def ref(name):
    return {'$ref': f'#/components/schemas/{name}'}


def arr(items, **extra):
    value = {'type': 'array', 'items': items}
    value.update(extra)
    return value


def nullable(schema, **extra):
    value = {'anyOf': [schema, {'type': 'null'}]}
    value.update(extra)
    return value


def obj(properties, required=None, description=None):
    schema = OrderedDict()
    schema['type'] = 'object'
    if description:
        schema['description'] = description
    schema['properties'] = OrderedDict(properties)
    if required:
        schema['required'] = list(required)
    return schema


def prop(type_name, **extra):
    value = OrderedDict([('type', type_name)])
    value.update(extra)
    return value


def ref_prop(name, **extra):
    value = OrderedDict([('$ref', f'#/components/schemas/{name}')])
    value.update(extra)
    return value


def problem_response(description):
    return OrderedDict([
        ('description', description),
        ('content', {'application/problem+json': {'schema': ref('Problem')}}),
    ])


def json_response(description, schema_name=None, array=False):
    schema = ref(schema_name) if schema_name else {'type': 'object'}
    if array:
        schema = arr(schema)
    return OrderedDict([
        ('description', description),
        ('content', {'application/json': {'schema': schema}}),
    ])


def page_response(description, item_name):
    return OrderedDict([
        ('description', description),
        ('content', {
            'application/json': {
                'schema': obj(OrderedDict([
                    ('items', arr(ref(item_name))),
                    ('page', prop('integer', format='int32')),
                    ('pageSize', prop('integer', format='int32')),
                    ('totalItems', prop('integer', format='int64')),
                    ('totalPages', prop('integer', format='int32')),
                ]), ['items', 'page', 'pageSize', 'totalItems', 'totalPages'])
            }
        }),
    ])


def no_content(description):
    return OrderedDict([('description', description)])


def query_param(name, description, schema=None, required=False):
    return OrderedDict([
        ('name', name),
        ('in', 'query'),
        ('required', required),
        ('description', description),
        ('schema', schema or prop('string')),
    ])


def path_param(name, description, schema=None):
    return OrderedDict([
        ('name', name),
        ('in', 'path'),
        ('required', True),
        ('description', description),
        ('schema', schema or prop('string')),
    ])


def json_body(schema_name):
    return OrderedDict([
        ('required', True),
        ('content', {'application/json': {'schema': ref(schema_name)}}),
    ])


def operation(tag, summary, operation_id, responses, description=None, parameters=None,
              request_body=None, security=None):
    op = OrderedDict()
    op['tags'] = [tag]
    op['summary'] = summary
    if description:
        op['description'] = description
    op['operationId'] = operation_id
    if parameters:
        op['parameters'] = parameters
    if request_body is not None:
        op['requestBody'] = request_body
    op['responses'] = responses
    if security is not None:
        op['security'] = security
    return op


BEARER = [{'bearerAuth': []}]
ADMIN_RESPONSES_TAIL = OrderedDict([
    ('401', problem_response('INVALID_TOKEN or TOKEN_EXPIRED')),
    ('403', problem_response('FORBIDDEN (ADMIN role required)')),
])

schemas = doc['components']['schemas']

# ---- Phase 2 schemas ----
schemas['CategoryTreeNode'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('description', nullable(prop('string'))),
    ('imageUrl', nullable(prop('string'))),
    ('displayOrder', prop('integer', format='int32')),
    ('isActive', prop('boolean')),
    ('children', arr(ref('CategoryTreeNode'))),
], ['id', 'name', 'slug', 'displayOrder', 'isActive', 'children'])

schemas['CategoryBreadcrumb'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
], ['id', 'name', 'slug'])

schemas['CategoryDetailResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('description', nullable(prop('string'))),
    ('imageUrl', nullable(prop('string'))),
    ('displayOrder', prop('integer', format='int32')),
    ('isActive', prop('boolean')),
    ('breadcrumb', arr(ref('CategoryBreadcrumb'))),
    ('children', arr(ref('CategoryTreeNode'))),
], ['id', 'name', 'slug', 'displayOrder', 'isActive', 'breadcrumb', 'children'])

schemas['ColorFilterOption'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('hexCode', prop('string', pattern='^#[0-9A-Fa-f]{6}$')),
], ['id', 'name', 'slug', 'hexCode'])

schemas['SizeFilterOption'] = obj([
    ('id', prop('integer', format='int64')),
    ('code', prop('string')),
    ('label', prop('string')),
], ['id', 'code', 'label'])

schemas['CatalogFiltersResponse'] = obj([
    ('colors', arr(ref('ColorFilterOption'))),
    ('sizes', arr(ref('SizeFilterOption'))),
], ['colors', 'sizes'])

schemas['ProductColorSwatch'] = obj([
    ('colorId', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('hexCode', prop('string')),
], ['colorId', 'name', 'slug', 'hexCode'])

schemas['ProductCardResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('basePrice', prop('string', description='Decimal string, e.g. "8900.00"')),
    ('currency', prop('string')),
    ('priceFrom', prop('string', description='Lowest effective variant price as a decimal string')),
    ('primaryImage', nullable(prop('string'))),
    ('primaryImageAlt', nullable(prop('string'))),
    ('hoverImage', nullable(prop('string'))),
    ('hoverImageAlt', nullable(prop('string'))),
    ('colors', arr(ref('ProductColorSwatch'))),
    ('ratingAverage', prop('number')),
    ('reviewCount', prop('integer', format='int32')),
    ('inStock', prop('boolean')),
    ('isFeatured', prop('boolean')),
], ['id', 'name', 'slug', 'basePrice', 'currency', 'priceFrom', 'colors', 'ratingAverage', 'reviewCount', 'inStock', 'isFeatured'])

schemas['ProductImageResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('url', prop('string')),
    ('altText', prop('string')),
    ('productColorId', nullable(prop('integer', format='int64'))),
    ('displayOrder', prop('integer', format='int32')),
    ('isPrimary', prop('boolean')),
], ['id', 'url', 'altText', 'displayOrder', 'isPrimary'])

schemas['ProductSizeOption'] = obj([
    ('sizeId', prop('integer', format='int64')),
    ('code', prop('string')),
    ('label', prop('string')),
    ('variantId', prop('integer', format='int64')),
    ('sku', prop('string')),
    ('price', prop('string', description='Effective unit price as a decimal string')),
    ('availableQuantity', prop('integer', format='int32')),
    ('inStock', prop('boolean')),
    ('lowStockThreshold', prop('integer', format='int32')),
    ('lowStock', prop('boolean')),
], ['sizeId', 'code', 'label', 'variantId', 'sku', 'price', 'availableQuantity', 'inStock', 'lowStockThreshold', 'lowStock'])

schemas['ProductColorOption'] = obj([
    ('productColorId', prop('integer', format='int64')),
    ('colorId', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('hexCode', prop('string')),
    ('galleryImageIds', arr(prop('integer', format='int64'))),
    ('sizes', arr(ref('ProductSizeOption'))),
], ['productColorId', 'colorId', 'name', 'slug', 'hexCode', 'galleryImageIds', 'sizes'])

schemas['ProductDetailResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('shortDescription', nullable(prop('string'))),
    ('description', prop('string')),
    ('basePrice', prop('string')),
    ('currency', prop('string')),
    ('category', obj([
        ('id', prop('integer', format='int64')),
        ('name', prop('string')),
        ('slug', prop('string')),
    ], ['id', 'name', 'slug'])),
    ('ratingAverage', prop('number')),
    ('reviewCount', prop('integer', format='int32')),
    ('isFeatured', prop('boolean')),
    ('images', arr(ref('ProductImageResponse'))),
    ('colors', arr(ref('ProductColorOption'))),
], ['id', 'name', 'slug', 'description', 'basePrice', 'currency', 'category', 'ratingAverage', 'reviewCount', 'isFeatured', 'images', 'colors'])

# Admin catalogue
schemas['AdminCategoryNode'] = obj([
    ('id', prop('integer', format='int64')),
    ('parentId', nullable(prop('integer', format='int64'))),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('description', nullable(prop('string'))),
    ('imageKey', nullable(prop('string'))),
    ('imageUrl', nullable(prop('string'))),
    ('displayOrder', prop('integer', format='int32')),
    ('isActive', prop('boolean')),
    ('children', arr(ref('AdminCategoryNode'))),
], ['id', 'name', 'slug', 'displayOrder', 'isActive', 'children'])

schemas['CategoryRequest'] = obj([
    ('name', prop('string', maxLength=100)),
    ('slug', prop('string', maxLength=120, pattern='^[a-z0-9]+(?:-[a-z0-9]+)*$')),
    ('description', nullable(prop('string', maxLength=5000))),
    ('parentId', nullable(prop('integer', format='int64'))),
    ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
    ('isActive', nullable(prop('boolean'))),
], ['name', 'slug'])

schemas['AdminColorResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('hexCode', prop('string')),
    ('isActive', prop('boolean')),
], ['id', 'name', 'slug', 'hexCode', 'isActive'])

schemas['ColorRequest'] = obj([
    ('name', prop('string', maxLength=60)),
    ('slug', prop('string', maxLength=60, pattern='^[a-z0-9]+(?:-[a-z0-9]+)*$')),
    ('hexCode', prop('string', pattern='^#[0-9A-Fa-f]{6}$')),
    ('isActive', nullable(prop('boolean'))),
], ['name', 'slug', 'hexCode'])

schemas['AdminSizeResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('code', prop('string')),
    ('label', prop('string')),
    ('displayOrder', prop('integer', format='int32')),
    ('isActive', prop('boolean')),
], ['id', 'code', 'label', 'displayOrder', 'isActive'])

schemas['SizeRequest'] = obj([
    ('code', prop('string', maxLength=20, pattern='^[A-Za-z0-9-]+$')),
    ('label', prop('string', maxLength=30)),
    ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
    ('isActive', nullable(prop('boolean'))),
], ['code', 'label'])

schemas['SizeUpdateRequest'] = obj([
    ('label', prop('string', maxLength=30)),
    ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
    ('isActive', nullable(prop('boolean'))),
], ['label'])

product_fields = [
    ('name', prop('string', maxLength=200)),
    ('slug', prop('string', maxLength=220, pattern='^[a-z0-9]+(?:-[a-z0-9]+)*$')),
    ('categoryId', prop('integer', format='int64')),
    ('shortDescription', nullable(prop('string', maxLength=500))),
    ('description', prop('string')),
    ('basePrice', prop('number', description='Decimal amount with up to 2 fraction digits')),
    ('currency', prop('string', pattern='^[A-Z]{3}$')),
    ('isFeatured', nullable(prop('boolean'))),
]
schemas['ProductCreateRequest'] = obj(product_fields, ['name', 'slug', 'categoryId', 'description', 'basePrice', 'currency'])

schemas['ProductUpdateRequest'] = obj(product_fields + [
    ('status', prop('string', enum=['DRAFT', 'ACTIVE', 'ARCHIVED'])),
    ('version', prop('integer', format='int32', minimum=0)),
], ['name', 'slug', 'categoryId', 'description', 'basePrice', 'currency', 'isFeatured', 'status', 'version'])

schemas['ProductColorCreateRequest'] = obj([
    ('colorId', prop('integer', format='int64')),
    ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
], ['colorId'])

schemas['ProductColorUpdateRequest'] = obj([
    ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
    ('isActive', prop('boolean')),
], ['isActive'])

schemas['AdminProductColorResponse'] = obj([
    ('productColorId', prop('integer', format='int64')),
    ('colorId', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('hexCode', prop('string')),
    ('displayOrder', prop('integer', format='int32')),
    ('isActive', prop('boolean')),
], ['productColorId', 'colorId', 'name', 'slug', 'hexCode', 'displayOrder', 'isActive'])

schemas['VariantCreateRequest'] = obj([
    ('productColorId', prop('integer', format='int64')),
    ('sizeId', prop('integer', format='int64')),
    ('sku', prop('string', maxLength=64)),
    ('priceOverride', nullable(prop('number'))),
    ('initialStock', nullable(prop('integer', format='int32', minimum=0))),
], ['productColorId', 'sizeId', 'sku'])

schemas['VariantUpdateRequest'] = obj([
    ('priceOverride', nullable(prop('number'))),
    ('isActive', prop('boolean')),
    ('version', prop('integer', format='int32', minimum=0)),
], ['isActive', 'version'])

schemas['AdminInventorySnapshot'] = obj([
    ('quantityOnHand', prop('integer', format='int32')),
    ('quantityReserved', prop('integer', format='int32')),
    ('availableQuantity', prop('integer', format='int32')),
    ('lowStockThreshold', prop('integer', format='int32')),
    ('lowStock', prop('boolean')),
    ('version', prop('integer', format='int32')),
], ['quantityOnHand', 'quantityReserved', 'availableQuantity', 'lowStockThreshold', 'lowStock', 'version'])

schemas['AdminVariantResponse'] = obj([
    ('variantId', prop('integer', format='int64')),
    ('productColorId', prop('integer', format='int64')),
    ('sizeId', prop('integer', format='int64')),
    ('sizeCode', prop('string')),
    ('sizeLabel', prop('string')),
    ('sku', prop('string')),
    ('priceOverride', nullable(prop('string'))),
    ('effectivePrice', prop('string')),
    ('isActive', prop('boolean')),
    ('version', prop('integer', format='int32')),
    ('inventory', ref('AdminInventorySnapshot')),
], ['variantId', 'productColorId', 'sizeId', 'sizeCode', 'sizeLabel', 'sku', 'effectivePrice', 'isActive', 'version', 'inventory'])

schemas['AdminImageResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('url', prop('string')),
    ('altText', prop('string')),
    ('productColorId', nullable(prop('integer', format='int64'))),
    ('displayOrder', prop('integer', format='int32')),
    ('isPrimary', prop('boolean')),
], ['id', 'url', 'altText', 'displayOrder', 'isPrimary'])

schemas['ImageUploadResponse'] = schemas['AdminImageResponse']

schemas['ImageUpdateRequest'] = obj([
    ('altText', prop('string', maxLength=255)),
    ('productColorId', nullable(prop('integer', format='int64'))),
    ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
    ('isPrimary', prop('boolean')),
], ['altText', 'isPrimary'])

schemas['AdminProductDetailResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('categoryId', prop('integer', format='int64')),
    ('categoryName', prop('string')),
    ('categorySlug', prop('string')),
    ('shortDescription', nullable(prop('string'))),
    ('description', prop('string')),
    ('basePrice', prop('string')),
    ('currency', prop('string')),
    ('status', prop('string', enum=['DRAFT', 'ACTIVE', 'ARCHIVED'])),
    ('isFeatured', prop('boolean')),
    ('ratingAverage', prop('number')),
    ('reviewCount', prop('integer', format='int32')),
    ('version', prop('integer', format='int32')),
    ('createdAt', prop('string', format='date-time')),
    ('updatedAt', prop('string', format='date-time')),
    ('images', arr(ref('AdminImageResponse'))),
    ('colors', arr(ref('AdminProductColorResponse'))),
    ('variants', arr(ref('AdminVariantResponse'))),
], ['id', 'name', 'slug', 'categoryId', 'categoryName', 'categorySlug', 'description', 'basePrice', 'currency', 'status', 'isFeatured', 'version', 'createdAt', 'updatedAt', 'images', 'colors', 'variants'])

schemas['AdminProductSummaryResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('name', prop('string')),
    ('slug', prop('string')),
    ('categoryId', prop('integer', format='int64')),
    ('categoryName', nullable(prop('string'))),
    ('status', prop('string', enum=['DRAFT', 'ACTIVE', 'ARCHIVED'])),
    ('basePrice', prop('string')),
    ('priceFrom', prop('string')),
    ('currency', prop('string')),
    ('isFeatured', prop('boolean')),
    ('variantCount', prop('integer', format='int64')),
    ('primaryImage', nullable(prop('string'))),
    ('primaryImageAlt', nullable(prop('string'))),
    ('version', prop('integer', format='int32')),
    ('updatedAt', prop('string', format='date-time')),
], ['id', 'name', 'slug', 'categoryId', 'status', 'basePrice', 'priceFrom', 'currency', 'isFeatured', 'variantCount', 'version', 'updatedAt'])

# Inventory
schemas['InventoryAdjustmentRequest'] = obj([
    ('variantId', prop('integer', format='int64')),
    ('type', prop('string', enum=['STOCK_IN', 'ADJUSTMENT'])),
    ('onHandDelta', prop('integer', format='int32')),
    ('reason', nullable(prop('string', maxLength=255))),
], ['variantId', 'type', 'onHandDelta'])

schemas['InventoryViewResponse'] = obj([
    ('variantId', prop('integer', format='int64')),
    ('productId', nullable(prop('integer', format='int64'))),
    ('productName', nullable(prop('string'))),
    ('productSlug', nullable(prop('string'))),
    ('sku', prop('string')),
    ('colorName', nullable(prop('string'))),
    ('sizeLabel', nullable(prop('string'))),
    ('quantityOnHand', prop('integer', format='int32')),
    ('quantityReserved', prop('integer', format='int32')),
    ('availableQuantity', prop('integer', format='int32')),
    ('lowStockThreshold', prop('integer', format='int32')),
    ('lowStock', prop('boolean')),
    ('version', prop('integer', format='int32')),
    ('updatedAt', prop('string', format='date-time')),
], ['variantId', 'sku', 'quantityOnHand', 'quantityReserved', 'availableQuantity', 'lowStockThreshold', 'lowStock', 'version', 'updatedAt'])

schemas['InventoryMovementResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('variantId', prop('integer', format='int64')),
    ('orderId', nullable(prop('integer', format='int64'))),
    ('type', prop('string')),
    ('onHandDelta', prop('integer', format='int32')),
    ('reservedDelta', prop('integer', format='int32')),
    ('reason', nullable(prop('string'))),
    ('actorUserId', nullable(prop('integer', format='int64'))),
    ('createdAt', prop('string', format='date-time')),
], ['id', 'variantId', 'type', 'onHandDelta', 'reservedDelta', 'createdAt'])

# ---- Phase 2 paths ----
paths = doc['paths']

paths['/api/v1/categories'] = OrderedDict([
    ('get', operation('Catalog', 'Active category tree for navigation', 'getCategoryTree',
        OrderedDict([('200', json_response('Active category tree', 'CategoryTreeNode', array=True))]))),
])
paths['/api/v1/categories/{slug}'] = OrderedDict([
    ('get', operation('Catalog', 'Active category detail, breadcrumb and children', 'getCategoryDetail',
        OrderedDict([
            ('200', json_response('Category detail', 'CategoryDetailResponse')),
            ('404', problem_response('RESOURCE_NOT_FOUND (missing or inactive category)')),
        ]),
        parameters=[path_param('slug', 'Category slug')])),
])
paths['/api/v1/catalog/filters'] = OrderedDict([
    ('get', operation('Catalog', 'Active colours and sizes for shop filters', 'getCatalogFilters',
        OrderedDict([('200', json_response('Filter values', 'CatalogFiltersResponse'))]))),
])
paths['/api/v1/products'] = OrderedDict([
    ('get', operation('Catalog', 'Paginated product cards with catalog filters and sorting', 'listProducts',
        OrderedDict([
            ('200', page_response('Product card page', 'ProductCardResponse')),
            ('400', problem_response('VALIDATION_FAILED (page, pageSize, sort, minPrice or maxPrice invalid)')),
            ('404', problem_response('RESOURCE_NOT_FOUND (unknown or inactive category/colour/size filter)')),
        ]),
        parameters=[
            query_param('category', 'Category slug; includes active descendants'),
            query_param('q', 'Full-text search term (quotes and wildcards are treated literally)'),
            query_param('color', 'Colour slug'),
            query_param('size', 'Size code'),
            query_param('minPrice', 'Minimum effective price', prop('number', minimum=0)),
            query_param('maxPrice', 'Maximum effective price', prop('number', minimum=0)),
            query_param('sort', 'Sort order', prop('string', enum=['newest', 'price_asc', 'price_desc', 'rating', 'featured'], default='newest')),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
paths['/api/v1/products/{slug}'] = OrderedDict([
    ('get', operation('Catalog', 'Full public product detail with colours, galleries, variants and availability', 'getProductDetail',
        OrderedDict([
            ('200', json_response('Public product detail', 'ProductDetailResponse')),
            ('404', problem_response('PRODUCT_NOT_FOUND (missing, draft, archived or inactive category)')),
        ]),
        parameters=[path_param('slug', 'Product slug')])),
])
paths['/api/v1/media/{folder}/{productId}/{filename}'] = OrderedDict([
    ('get', operation('Media', 'Fetch a stored product image by its generated storage key', 'getMedia',
        OrderedDict([
            ('200', OrderedDict([
                ('description', 'Stored image bytes'),
                ('content', {
                    'image/jpeg': {'schema': {'type': 'string', 'format': 'binary'}},
                    'image/png': {'schema': {'type': 'string', 'format': 'binary'}},
                    'image/webp': {'schema': {'type': 'string', 'format': 'binary'}},
                }),
            ])),
            ('404', problem_response('RESOURCE_NOT_FOUND (unknown or invalid storage key)')),
        ]),
        parameters=[
            path_param('folder', 'Storage folder (products)'),
            path_param('productId', 'Product identifier segment'),
            path_param('filename', 'Generated filename (32 hex characters plus extension)'),
        ])),
])

admin_write_common = [
    ('400', problem_response('VALIDATION_FAILED')),
] + list(ADMIN_RESPONSES_TAIL.items())


def admin_responses(*statuses, success_key='200', success_value=None):
    responses = OrderedDict()
    for status in statuses:
        if status in ('200', '201', '204') and success_value is not None:
            responses[status] = success_value
        elif status == '400':
            responses[status] = problem_response('VALIDATION_FAILED')
        elif status == '401':
            responses[status] = problem_response('INVALID_TOKEN or TOKEN_EXPIRED')
        elif status == '403':
            responses[status] = problem_response('FORBIDDEN (ADMIN role required)')
        elif status == '404':
            responses[status] = problem_response('RESOURCE_NOT_FOUND')
        elif status == '409':
            responses[status] = problem_response('Conflict: SLUG_TAKEN, SIZE_CODE_TAKEN, CATEGORY_CYCLE, SKU_TAKEN, STALE_RESOURCE, PRODUCT_NOT_PUBLISHABLE, RESOURCE_IN_USE or INVENTORY_BELOW_RESERVED')
        elif status == '413':
            responses[status] = problem_response('FILE_TOO_LARGE (image exceeds 5 MB)')
        elif status == '415':
            responses[status] = problem_response('UNSUPPORTED_MEDIA_TYPE (content sniffing rejects non-JPEG/PNG/WebP bytes)')
        else:
            raise ValueError(status)
    return responses


def admin_op(tag, summary, operation_id, statuses, success_schema=None, success_desc='OK',
             parameters=None, request_body=None, description=None, array=False):
    success = json_response(success_desc, success_schema, array=array) if success_schema else no_content(success_desc)
    responses = admin_responses(*statuses, success_value=success)
    responses.setdefault('401', problem_response('INVALID_TOKEN or TOKEN_EXPIRED'))
    responses.setdefault('403', problem_response('FORBIDDEN (ADMIN role required)'))
    return operation(tag, summary, operation_id, responses,
                     description=description, parameters=parameters, request_body=request_body, security=BEARER)


# Admin categories
paths['/api/v1/admin/categories'] = OrderedDict([
    ('get', admin_op('Admin catalogue', 'Full category tree including inactive categories', 'adminListCategories',
        ['200'], 'AdminCategoryNode', 'Category tree', array=True)),
    ('post', admin_op('Admin catalogue', 'Create a category', 'adminCreateCategory',
        ['201', '400', '401', '403', '404', '409'], 'AdminCategoryNode', 'Created category',
        request_body=json_body('CategoryRequest'))),
])
paths['/api/v1/admin/categories/{id}'] = OrderedDict([
    ('put', admin_op('Admin catalogue', 'Update a category', 'adminUpdateCategory',
        ['200', '400', '401', '403', '404', '409'], 'AdminCategoryNode', 'Updated category',
        parameters=[path_param('id', 'Category id', prop('integer', format='int64'))],
        request_body=json_body('CategoryRequest'))),
    ('delete', admin_op('Admin catalogue', 'Delete an unused category', 'adminDeleteCategory',
        ['204', '401', '403', '404', '409'], success_desc='Category deleted',
        description='Fails with 409 RESOURCE_IN_USE when the category has products or children.',
        parameters=[path_param('id', 'Category id', prop('integer', format='int64'))])),
])
# Admin colors
paths['/api/v1/admin/colors'] = OrderedDict([
    ('get', admin_op('Admin catalogue', 'List all colours including inactive ones', 'adminListColors',
        ['200'], 'AdminColorResponse', 'Colours', array=True)),
    ('post', admin_op('Admin catalogue', 'Create a colour', 'adminCreateColor',
        ['201', '400', '401', '403', '409'], 'AdminColorResponse', 'Created colour',
        request_body=json_body('ColorRequest'))),
])
paths['/api/v1/admin/colors/{id}'] = OrderedDict([
    ('put', admin_op('Admin catalogue', 'Update a colour', 'adminUpdateColor',
        ['200', '400', '401', '403', '404', '409'], 'AdminColorResponse', 'Updated colour',
        parameters=[path_param('id', 'Colour id', prop('integer', format='int64'))],
        request_body=json_body('ColorRequest'))),
    ('delete', admin_op('Admin catalogue', 'Delete an unreferenced colour', 'adminDeleteColor',
        ['204', '401', '403', '404', '409'], success_desc='Colour deleted',
        description='Fails with 409 RESOURCE_IN_USE when referenced by a product.',
        parameters=[path_param('id', 'Colour id', prop('integer', format='int64'))])),
])
# Admin sizes
paths['/api/v1/admin/sizes'] = OrderedDict([
    ('get', admin_op('Admin catalogue', 'List all sizes including inactive ones', 'adminListSizes',
        ['200'], 'AdminSizeResponse', 'Sizes', array=True)),
    ('post', admin_op('Admin catalogue', 'Create a size', 'adminCreateSize',
        ['201', '400', '401', '403', '409'], 'AdminSizeResponse', 'Created size',
        request_body=json_body('SizeRequest'))),
])
paths['/api/v1/admin/sizes/{id}'] = OrderedDict([
    ('put', admin_op('Admin catalogue', 'Update a size label, order and active flag', 'adminUpdateSize',
        ['200', '400', '401', '403', '404', '409'], 'AdminSizeResponse', 'Updated size',
        parameters=[path_param('id', 'Size id', prop('integer', format='int64'))],
        request_body=json_body('SizeUpdateRequest'))),
    ('delete', admin_op('Admin catalogue', 'Delete an unreferenced size', 'adminDeleteSize',
        ['204', '401', '403', '404', '409'], success_desc='Size deleted',
        description='Fails with 409 RESOURCE_IN_USE when referenced by a variant.',
        parameters=[path_param('id', 'Size id', prop('integer', format='int64'))])),
])

# Admin products
paths['/api/v1/admin/products'] = OrderedDict([
    ('get', admin_op('Admin catalogue', 'Paged admin product list with q, status and category filters', 'adminListProducts',
        ['200', '400', '401', '403'], 'AdminProductSummaryResponse', 'Product summaries', array=False,
        parameters=[
            query_param('q', 'Case-insensitive product name or slug search'),
            query_param('status', 'Product status filter', prop('string', enum=['DRAFT', 'ACTIVE', 'ARCHIVED'])),
            query_param('categoryId', 'Category id filter', prop('integer', format='int64')),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
    ('post', admin_op('Admin catalogue', 'Create a product in DRAFT status', 'adminCreateProduct',
        ['201', '400', '401', '403', '404', '409'], 'AdminProductDetailResponse', 'Created draft product',
        request_body=json_body('ProductCreateRequest'))),
])
# Note: adminListProducts wraps a page, so rewrite its 200 response to use the page envelope.
paths['/api/v1/admin/products']['get']['responses']['200'] = page_response('Admin product summary page', 'AdminProductSummaryResponse')

paths['/api/v1/admin/products/{id}'] = OrderedDict([
    ('get', admin_op('Admin catalogue', 'Full admin product view including colours, variants, images and inventory snapshots', 'adminGetProduct',
        ['200', '401', '403', '404'], 'AdminProductDetailResponse', 'Admin product detail',
        parameters=[path_param('id', 'Product id', prop('integer', format='int64'))])),
    ('put', admin_op('Admin catalogue', 'Update core product fields and status with optimistic locking', 'adminUpdateProduct',
        ['200', '400', '401', '403', '404', '409'], 'AdminProductDetailResponse', 'Updated product',
        description='Requires the current version; a mismatch returns 409 STALE_RESOURCE. Moving to ACTIVE without an active variant or primary image returns 409 PRODUCT_NOT_PUBLISHABLE.',
        parameters=[path_param('id', 'Product id', prop('integer', format='int64'))],
        request_body=json_body('ProductUpdateRequest'))),
    ('delete', admin_op('Admin catalogue', 'Delete a never-published draft with no references', 'adminDeleteProduct',
        ['204', '401', '403', '404', '409'], success_desc='Draft deleted',
        description='Only DRAFT products without stock movements can be deleted; otherwise 409 RESOURCE_IN_USE.',
        parameters=[path_param('id', 'Product id', prop('integer', format='int64'))])),
])
paths['/api/v1/admin/products/{id}/colors'] = OrderedDict([
    ('post', admin_op('Admin catalogue', 'Attach a colour to a product', 'adminAddProductColor',
        ['201', '400', '401', '403', '404', '409'], 'AdminProductColorResponse', 'Attached colour',
        parameters=[path_param('id', 'Product id', prop('integer', format='int64'))],
        request_body=json_body('ProductColorCreateRequest'))),
])
paths['/api/v1/admin/products/{id}/colors/{productColorId}'] = OrderedDict([
    ('put', admin_op('Admin catalogue', "Update a product colour's display order and active flag", 'adminUpdateProductColor',
        ['200', '400', '401', '403', '404'], 'AdminProductColorResponse', 'Updated product colour',
        parameters=[
            path_param('id', 'Product id', prop('integer', format='int64')),
            path_param('productColorId', 'Product colour id', prop('integer', format='int64')),
        ],
        request_body=json_body('ProductColorUpdateRequest'))),
    ('delete', admin_op('Admin catalogue', 'Remove a product colour when its variants have no stock movements', 'adminDeleteProductColor',
        ['204', '401', '403', '404', '409'], success_desc='Product colour removed',
        parameters=[
            path_param('id', 'Product id', prop('integer', format='int64')),
            path_param('productColorId', 'Product colour id', prop('integer', format='int64')),
        ])),
])
paths['/api/v1/admin/products/{id}/variants'] = OrderedDict([
    ('post', admin_op('Admin catalogue', 'Create a variant, its inventory row and an optional initial STOCK_IN movement', 'adminCreateVariant',
        ['201', '400', '401', '403', '404', '409'], 'AdminVariantResponse', 'Created variant',
        parameters=[path_param('id', 'Product id', prop('integer', format='int64'))],
        request_body=json_body('VariantCreateRequest'))),
])
paths['/api/v1/admin/products/{id}/variants/{variantId}'] = OrderedDict([
    ('put', admin_op('Admin catalogue', "Update a variant's price override and active flag with optimistic locking", 'adminUpdateVariant',
        ['200', '400', '401', '403', '404', '409'], 'AdminVariantResponse', 'Updated variant',
        parameters=[
            path_param('id', 'Product id', prop('integer', format='int64')),
            path_param('variantId', 'Variant id', prop('integer', format='int64')),
        ],
        request_body=json_body('VariantUpdateRequest'))),
    ('delete', admin_op('Admin catalogue', 'Delete an unreferenced variant or deactivate one with stock movements', 'adminDeleteVariant',
        ['204', '401', '403', '404'], success_desc='Variant deleted or deactivated',
        parameters=[
            path_param('id', 'Product id', prop('integer', format='int64')),
            path_param('variantId', 'Variant id', prop('integer', format='int64')),
        ])),
])
paths['/api/v1/admin/products/{id}/images'] = OrderedDict([
    ('post', admin_op('Admin catalogue', 'Upload a JPEG, PNG or WebP image up to 5 MB; metadata is stripped and the key is generated', 'adminUploadProductImage',
        ['201', '400', '401', '403', '404', '413', '415'], 'ImageUploadResponse', 'Uploaded image metadata',
        description='Multipart form data. The service sniffs the real image format, strips EXIF/XMP/text metadata, never uses the client filename and generates products/{productId}/{32-hex}.{jpg|png|webp}. The first image becomes primary automatically; uploading with isPrimary=true clears the previous primary in the same transaction.',
        parameters=[path_param('id', 'Product id', prop('integer', format='int64'))],
        request_body=OrderedDict([
            ('required', True),
            ('content', {
                'multipart/form-data': {
                    'schema': obj([
                        ('file', prop('string', format='binary')),
                        ('altText', prop('string', maxLength=255)),
                        ('productColorId', nullable(prop('integer', format='int64'))),
                        ('displayOrder', nullable(prop('integer', format='int32', minimum=0))),
                        ('isPrimary', nullable(prop('boolean'))),
                    ], ['file', 'altText'])
                }
            }),
        ]))),
])
paths['/api/v1/admin/products/{id}/images/{imageId}'] = OrderedDict([
    ('put', admin_op('Admin catalogue', 'Update image alt text, gallery colour, display order and primary flag', 'adminUpdateProductImage',
        ['200', '400', '401', '403', '404', '409'], 'ImageUploadResponse', 'Updated image metadata',
        parameters=[
            path_param('id', 'Product id', prop('integer', format='int64')),
            path_param('imageId', 'Image id', prop('integer', format='int64')),
        ],
        request_body=json_body('ImageUpdateRequest'))),
    ('delete', admin_op('Admin catalogue', 'Delete image metadata and its stored object', 'adminDeleteProductImage',
        ['204', '401', '403', '404'], success_desc='Image deleted',
        parameters=[
            path_param('id', 'Product id', prop('integer', format='int64')),
            path_param('imageId', 'Image id', prop('integer', format='int64')),
        ])),
])

# Admin inventory
paths['/api/v1/admin/inventory'] = OrderedDict([
    ('get', admin_op('Admin inventory', 'Paged stock view with q and lowStock filters', 'adminListInventory',
        ['200', '400', '401', '403'], 'InventoryViewResponse', 'Inventory page',
        parameters=[
            query_param('q', 'Case-insensitive SKU or product name search'),
            query_param('lowStock', 'Only rows with available quantity at or below the threshold', prop('boolean', default=False)),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
paths['/api/v1/admin/inventory']['get']['responses']['200'] = page_response('Inventory view page', 'InventoryViewResponse')

paths['/api/v1/admin/inventory/adjustments'] = OrderedDict([
    ('post', admin_op('Admin inventory', 'Apply a STOCK_IN or ADJUSTMENT movement and update stock atomically', 'adminAdjustInventory',
        ['200', '400', '401', '403', '404', '409'], 'InventoryViewResponse', 'Updated stock view',
        description='STOCK_IN requires a positive onHandDelta. ADJUSTMENT requires a non-zero onHandDelta and a reason. Adjustments cannot take on-hand stock below quantity_reserved (409 INVENTORY_BELOW_RESERVED). Moves are append-only.',
        request_body=json_body('InventoryAdjustmentRequest'))),
])
paths['/api/v1/admin/inventory/{variantId}/movements'] = OrderedDict([
    ('get', admin_op('Admin inventory', 'Paged append-only stock ledger for a variant', 'adminListInventoryMovements',
        ['200', '400', '401', '403', '404'], 'InventoryMovementResponse', 'Movement page',
        parameters=[
            path_param('variantId', 'Variant id', prop('integer', format='int64')),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
paths['/api/v1/admin/inventory/{variantId}/movements']['get']['responses']['200'] = page_response('Inventory movement page', 'InventoryMovementResponse')

# ---- Phase 3: cart, addresses, checkout, orders, payments, admin orders, webhooks ----
def string_prop(**extra):
    return prop('string', **extra)


def header_param(name, description, required=True):
    return OrderedDict([
        ('name', name),
        ('in', 'header'),
        ('required', required),
        ('description', description),
        ('schema', prop('string')),
    ])


def p3_responses(statuses, success=None):
    responses = OrderedDict()
    for status in statuses:
        if status in ('200', '201', '202', '204'):
            if success is None:
                responses[status] = no_content('No Content')
            else:
                responses[status] = success
        elif status == '400':
            responses[status] = problem_response('VALIDATION_FAILED or INVALID_SIGNATURE')
        elif status == '401':
            responses[status] = problem_response('INVALID_TOKEN or TOKEN_EXPIRED')
        elif status == '403':
            responses[status] = problem_response('FORBIDDEN (ADMIN role required)')
        elif status == '404':
            responses[status] = problem_response('RESOURCE_NOT_FOUND (missing resource or not owned by the caller)')
        elif status == '409':
            responses[status] = problem_response(
                'Conflict: INSUFFICIENT_STOCK, CART_EMPTY, IDEMPOTENCY_KEY_REUSED, '
                'INVALID_STATE_TRANSITION, ORDER_NOT_PAYABLE, TOO_MANY_OPEN_COD_ORDERS, '
                'REFUND_NOT_ALLOWED or RESERVATION_EXPIRED')
        elif status == '422':
            responses[status] = problem_response('PARTIAL_REFUND_UNSUPPORTED')
        elif status == '502':
            responses[status] = problem_response('PAYMENT_PROVIDER_ERROR')
        else:
            raise ValueError(status)
    return responses


def p3_op(tag, summary, operation_id, statuses, success_schema=None, success_desc='OK',
          success_array=False, success_page=None, request_body=None, parameters=None,
          description=None, public=False):
    if success_page is not None:
        success = page_response(success_desc, success_page)
    elif success_schema is not None:
        success = json_response(success_desc, success_schema, array=success_array)
    else:
        success = None
    return operation(tag, summary, operation_id, p3_responses(statuses, success),
                     description=description, parameters=parameters,
                     request_body=request_body, security=None if public else BEARER)


# Schemas
schemas['AddressRequest'] = obj([
    ('label', nullable(string_prop(maxLength=30))),
    ('recipientName', string_prop(maxLength=160)),
    ('phone', string_prop(pattern=r'^(?:07\d{8}|\+947\d{8})$')),
    ('line1', string_prop(maxLength=200)),
    ('line2', nullable(string_prop(maxLength=200))),
    ('province', string_prop(maxLength=100, description='One of the nine Sri Lankan provinces')),
    ('district', string_prop(maxLength=100, description='One of the twenty-five Sri Lankan districts')),
    ('city', string_prop(maxLength=100)),
    ('postalCode', string_prop(pattern=r'^\d{5}$')),
    ('countryCode', string_prop(pattern=r'^LK$', default='LK')),
    ('isDefaultShipping', nullable(prop('boolean'))),
    ('isDefaultBilling', nullable(prop('boolean'))),
], ['recipientName', 'phone', 'line1', 'province', 'district', 'city', 'postalCode'])

schemas['AddressResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('label', nullable(string_prop())),
    ('recipientName', string_prop()),
    ('phone', string_prop(description='Normalised E.164 (+94...) phone number')),
    ('line1', string_prop()),
    ('line2', nullable(string_prop())),
    ('province', string_prop()),
    ('district', string_prop()),
    ('city', string_prop()),
    ('postalCode', string_prop()),
    ('countryCode', string_prop(example='LK')),
    ('isDefaultShipping', prop('boolean')),
    ('isDefaultBilling', prop('boolean')),
    ('createdAt', string_prop(format='date-time')),
    ('updatedAt', string_prop(format='date-time')),
], ['id', 'recipientName', 'phone', 'line1', 'province', 'district', 'city',
    'postalCode', 'countryCode', 'isDefaultShipping', 'isDefaultBilling', 'createdAt', 'updatedAt'])

schemas['SetDefaultAddressRequest'] = obj([
    ('type', string_prop(enum=['SHIPPING', 'BILLING'])),
], ['type'])

schemas['CartItemResponse'] = obj([
    ('variantId', prop('integer', format='int64')),
    ('productId', prop('integer', format='int64')),
    ('productName', string_prop()),
    ('productSlug', string_prop()),
    ('variantSku', string_prop()),
    ('colorName', string_prop()),
    ('sizeLabel', string_prop()),
    ('imageUrl', nullable(string_prop())),
    ('unitPrice', string_prop(example='4500.00')),
    ('quantity', prop('integer', format='int32', minimum=1, maximum=99)),
    ('lineTotal', string_prop(example='9000.00')),
    ('availability', string_prop(enum=['OK', 'LOW_STOCK', 'INSUFFICIENT_STOCK', 'UNAVAILABLE'])),
    ('availableQuantity', prop('integer', format='int32')),
], ['variantId', 'productId', 'productName', 'productSlug', 'variantSku', 'colorName',
    'sizeLabel', 'unitPrice', 'quantity', 'lineTotal', 'availability', 'availableQuantity'])

schemas['CartResponse'] = obj([
    ('items', arr(ref('CartItemResponse'))),
    ('subtotal', string_prop(example='9000.00')),
    ('currency', string_prop(example='LKR')),
    ('totalQuantity', prop('integer', format='int32')),
], ['items', 'subtotal', 'currency', 'totalQuantity'])

schemas['AddCartItemRequest'] = obj([
    ('variantId', prop('integer', format='int64', minimum=1)),
    ('quantity', prop('integer', format='int32', minimum=1, maximum=99)),
], ['variantId', 'quantity'])

schemas['UpdateCartItemRequest'] = obj([
    ('quantity', prop('integer', format='int32', minimum=1, maximum=99)),
], ['quantity'])

schemas['CheckoutPreviewRequest'] = obj([
    ('shippingAddressId', prop('integer', format='int64', minimum=1)),
    ('billingAddressId', nullable(prop('integer', format='int64', minimum=1))),
], ['shippingAddressId'])

schemas['PreviewItem'] = obj([
    ('variantId', prop('integer', format='int64')),
    ('productId', prop('integer', format='int64')),
    ('productName', string_prop()),
    ('productSlug', string_prop()),
    ('variantSku', string_prop()),
    ('colorName', string_prop()),
    ('sizeLabel', string_prop()),
    ('imageUrl', nullable(string_prop())),
    ('unitPrice', string_prop()),
    ('quantity', prop('integer', format='int32')),
    ('lineTotal', string_prop()),
    ('availability', string_prop(enum=['OK', 'LOW_STOCK', 'INSUFFICIENT_STOCK', 'UNAVAILABLE'])),
    ('availableQuantity', prop('integer', format='int32')),
], ['variantId', 'productId', 'productName', 'productSlug', 'variantSku', 'colorName',
    'sizeLabel', 'unitPrice', 'quantity', 'lineTotal', 'availability', 'availableQuantity'])

schemas['CheckoutPreviewResponse'] = obj([
    ('items', arr(ref('PreviewItem'))),
    ('subtotal', string_prop()),
    ('shippingFee', string_prop(example='350.00')),
    ('taxTotal', string_prop(example='0.00')),
    ('discountTotal', string_prop(example='0.00')),
    ('grandTotal', string_prop()),
    ('currency', string_prop(example='LKR')),
    ('warnings', arr(string_prop(), description='Checkout-blocking warnings for unavailable or insufficient-stock lines; LOW_STOCK is informational on item availability')),
], ['items', 'subtotal', 'shippingFee', 'taxTotal', 'discountTotal', 'grandTotal', 'currency', 'warnings'])

schemas['PlaceOrderRequest'] = obj([
    ('shippingAddressId', prop('integer', format='int64', minimum=1)),
    ('billingAddressId', nullable(prop('integer', format='int64', minimum=1))),
    ('paymentMethod', string_prop(enum=['COD', 'ONLINE'])),
], ['shippingAddressId', 'paymentMethod'])

schemas['OrderAddressResponse'] = obj([
    ('recipientName', string_prop()),
    ('phone', string_prop()),
    ('line1', string_prop()),
    ('line2', nullable(string_prop())),
    ('province', string_prop()),
    ('district', string_prop()),
    ('city', string_prop()),
    ('postalCode', string_prop()),
    ('countryCode', string_prop()),
], ['recipientName', 'phone', 'line1', 'province', 'district', 'city', 'postalCode', 'countryCode'])

schemas['OrderItemResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('variantId', prop('integer', format='int64')),
    ('productName', string_prop()),
    ('productSlug', string_prop()),
    ('variantSku', string_prop()),
    ('colorName', string_prop()),
    ('sizeLabel', string_prop()),
    ('imageUrl', nullable(string_prop())),
    ('unitPrice', string_prop()),
    ('quantity', prop('integer', format='int32')),
    ('lineTotal', string_prop()),
    ('reviewEligible', prop('boolean')),
], ['id', 'variantId', 'productName', 'productSlug', 'variantSku', 'colorName', 'sizeLabel',
    'unitPrice', 'quantity', 'lineTotal', 'reviewEligible'])

schemas['OrderStatusHistoryResponse'] = obj([
    ('fromStatus', nullable(string_prop())),
    ('toStatus', string_prop()),
    ('changedByUserId', nullable(prop('integer', format='int64'))),
    ('note', nullable(string_prop())),
    ('createdAt', string_prop(format='date-time')),
], ['fromStatus', 'toStatus', 'createdAt'])

schemas['PaymentSummaryResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('provider', string_prop(example='FAKE')),
    ('providerReference', string_prop()),
    ('status', string_prop(enum=['PENDING', 'PAID', 'FAILED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED', 'CHARGEBACK'])),
    ('amount', string_prop()),
    ('currency', string_prop(example='LKR')),
    ('methodDetail', nullable(string_prop())),
    ('redirectUrl', nullable(string_prop())),
    ('failureCode', nullable(string_prop())),
    ('failureMessage', nullable(string_prop())),
    ('paidAt', nullable(string_prop(format='date-time'))),
    ('refundedAt', nullable(string_prop(format='date-time'))),
    ('createdAt', string_prop(format='date-time')),
    ('updatedAt', string_prop(format='date-time')),
], ['id', 'provider', 'providerReference', 'status', 'amount', 'currency', 'createdAt', 'updatedAt'])

schemas['OrderResponse'] = obj([
    ('orderNumber', string_prop(example='CD-20261228-7KQ2M9XA')),
    ('status', string_prop(enum=['AWAITING_PAYMENT', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED'])),
    ('paymentMethod', string_prop(enum=['COD', 'ONLINE'])),
    ('currency', string_prop(example='LKR')),
    ('subtotal', string_prop()),
    ('shippingFee', string_prop()),
    ('taxTotal', string_prop()),
    ('discountTotal', string_prop()),
    ('grandTotal', string_prop()),
    ('placedAt', string_prop(format='date-time')),
    ('confirmedAt', nullable(string_prop(format='date-time'))),
    ('shippedAt', nullable(string_prop(format='date-time'))),
    ('deliveredAt', nullable(string_prop(format='date-time'))),
    ('cancelledAt', nullable(string_prop(format='date-time'))),
    ('cancellationReason', nullable(string_prop())),
    ('stockReservedUntil', nullable(string_prop(format='date-time'))),
    ('carrier', nullable(string_prop())),
    ('trackingNumber', nullable(string_prop())),
    ('trackingUrl', nullable(string_prop())),
    ('shippingAddress', ref('OrderAddressResponse')),
    ('billingAddress', nullable(ref('OrderAddressResponse'))),
    ('items', arr(ref('OrderItemResponse'))),
    ('statusHistory', arr(ref('OrderStatusHistoryResponse'))),
    ('payment', nullable(ref('PaymentSummaryResponse'))),
], ['orderNumber', 'status', 'paymentMethod', 'currency', 'subtotal', 'shippingFee',
    'taxTotal', 'discountTotal', 'grandTotal', 'placedAt', 'shippingAddress', 'items',
    'statusHistory'])

schemas['OrderSummaryResponse'] = obj([
    ('orderNumber', string_prop()),
    ('status', string_prop()),
    ('paymentMethod', string_prop()),
    ('currency', string_prop()),
    ('grandTotal', string_prop()),
    ('totalQuantity', prop('integer', format='int32')),
    ('placedAt', string_prop(format='date-time')),
    ('stockReservedUntil', nullable(string_prop(format='date-time'))),
    ('paymentStatus', nullable(string_prop())),
], ['orderNumber', 'status', 'paymentMethod', 'currency', 'grandTotal', 'totalQuantity', 'placedAt'])

schemas['PaymentRetryResponse'] = obj([
    ('orderNumber', string_prop()),
    ('stockReservedUntil', string_prop(format='date-time')),
    ('payment', ref('PaymentSummaryResponse')),
], ['orderNumber', 'stockReservedUntil', 'payment'])

schemas['CancelOrderRequest'] = obj([
    ('reason', nullable(string_prop(maxLength=500))),
])

schemas['CustomerSummaryResponse'] = obj([
    ('userId', prop('integer', format='int64')),
    ('email', string_prop()),
    ('firstName', string_prop()),
    ('lastName', string_prop()),
    ('phone', nullable(string_prop())),
], ['userId', 'email', 'firstName', 'lastName'])

schemas['StockMovementResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('variantId', prop('integer', format='int64')),
    ('type', string_prop()),
    ('onHandDelta', prop('integer', format='int32')),
    ('reservedDelta', prop('integer', format='int32')),
    ('reason', nullable(string_prop())),
    ('actorUserId', nullable(prop('integer', format='int64'))),
    ('createdAt', string_prop(format='date-time')),
], ['id', 'variantId', 'type', 'onHandDelta', 'reservedDelta', 'createdAt'])

schemas['AdminOrderSummaryResponse'] = obj([
    ('orderNumber', string_prop()),
    ('status', string_prop()),
    ('paymentMethod', string_prop()),
    ('currency', string_prop()),
    ('grandTotal', string_prop()),
    ('totalQuantity', prop('integer', format='int32')),
    ('placedAt', string_prop(format='date-time')),
    ('stockReservedUntil', nullable(string_prop(format='date-time'))),
    ('userId', prop('integer', format='int64')),
    ('customerEmail', string_prop()),
    ('customerName', string_prop()),
], ['orderNumber', 'status', 'paymentMethod', 'currency', 'grandTotal', 'totalQuantity',
    'placedAt', 'userId', 'customerEmail', 'customerName'])

schemas['AdminOrderDetailResponse'] = obj([
    ('orderNumber', string_prop()),
    ('status', string_prop()),
    ('paymentMethod', string_prop()),
    ('currency', string_prop()),
    ('subtotal', string_prop()),
    ('shippingFee', string_prop()),
    ('taxTotal', string_prop()),
    ('discountTotal', string_prop()),
    ('grandTotal', string_prop()),
    ('placedAt', string_prop(format='date-time')),
    ('confirmedAt', nullable(string_prop(format='date-time'))),
    ('shippedAt', nullable(string_prop(format='date-time'))),
    ('deliveredAt', nullable(string_prop(format='date-time'))),
    ('cancelledAt', nullable(string_prop(format='date-time'))),
    ('cancellationReason', nullable(string_prop())),
    ('stockReservedUntil', nullable(string_prop(format='date-time'))),
    ('carrier', nullable(string_prop())),
    ('trackingNumber', nullable(string_prop())),
    ('trackingUrl', nullable(string_prop())),
    ('customer', ref('CustomerSummaryResponse')),
    ('shippingAddress', ref('OrderAddressResponse')),
    ('billingAddress', nullable(ref('OrderAddressResponse'))),
    ('items', arr(ref('OrderItemResponse'))),
    ('payments', arr(ref('PaymentSummaryResponse'))),
    ('refunds', arr(ref('RefundSummaryResponse'))),
    ('statusHistory', arr(ref('OrderStatusHistoryResponse'))),
    ('stockMovements', arr(ref('StockMovementResponse'))),
], ['orderNumber', 'status', 'paymentMethod', 'currency', 'subtotal', 'shippingFee',
    'taxTotal', 'discountTotal', 'grandTotal', 'placedAt', 'customer', 'shippingAddress',
    'items', 'payments', 'refunds', 'statusHistory', 'stockMovements'])

schemas['PaymentConfigResponse'] = obj([
    ('fakeGatewayEnabled', prop('boolean')),
], ['fakeGatewayEnabled'])

schemas['FakeGatewaySimulationRequest'] = obj([
    ('outcome', string_prop(enum=['SUCCESS', 'FAILED', 'CANCELLED'])),
], ['outcome'])

schemas['FakeGatewaySimulationResponse'] = obj([
    ('orderNumber', string_prop()),
    ('outcome', string_prop()),
    ('orderStatus', string_prop()),
], ['orderNumber', 'outcome', 'orderStatus'])

schemas['WebhookAckResponse'] = obj([
    ('status', string_prop(example='OK')),
], ['status'])

# ---- Phase 4A: admin fulfilment, refunds and payment administration ----
schemas['ShipOrderRequest'] = obj([
    ('carrier', string_prop(maxLength=80)),
    ('trackingNumber', string_prop(maxLength=100)),
    ('trackingUrl', nullable(string_prop(maxLength=500))),
], ['carrier', 'trackingNumber'])

schemas['DeliverOrderRequest'] = obj([
    ('codCollected', nullable(prop('boolean', description='Required true for cash-on-delivery orders'))),
])

schemas['AdminCancelOrderRequest'] = obj([
    ('reason', string_prop(maxLength=500)),
    ('refusedCod', nullable(prop('boolean', description='Set true only to record the Section 9.7 exception for a SHIPPED cash-on-delivery parcel refused at the door (cancels the order and records RETURN movements). Omit for normal AWAITING_PAYMENT/PROCESSING cancellation.'))),
], ['reason'])

schemas['CreateRefundRequest'] = obj([
    ('reason', string_prop(maxLength=500)),
    ('amount', nullable(string_prop(description='Optional full refund amount; partial amounts return 422 PARTIAL_REFUND_UNSUPPORTED'))),
    ('note', nullable(string_prop(maxLength=500, description='Required when recording an offline COD refund'))),
], ['reason'])

schemas['RefundNoteRequest'] = obj([
    ('note', nullable(string_prop(maxLength=500))),
])

schemas['RefundSummaryResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('paymentId', prop('integer', format='int64')),
    ('orderId', prop('integer', format='int64')),
    ('amount', string_prop(example='2350.00')),
    ('currency', string_prop(example='LKR')),
    ('mode', string_prop(enum=['API', 'MANUAL'])),
    ('status', string_prop(enum=['REQUESTED', 'PROCESSING', 'MANUAL_PENDING', 'COMPLETED', 'FAILED', 'CANCELLED'])),
    ('reason', string_prop()),
    ('note', nullable(string_prop())),
    ('origin', string_prop(enum=['ADMIN', 'CUSTOMER', 'SYSTEM'])),
    ('providerReference', nullable(string_prop())),
    ('providerStatus', nullable(string_prop())),
    ('requestedByUserId', nullable(prop('integer', format='int64'))),
    ('confirmedByUserId', nullable(prop('integer', format='int64'))),
    ('confirmedAt', nullable(string_prop(format='date-time'))),
    ('createdAt', string_prop(format='date-time')),
    ('updatedAt', string_prop(format='date-time')),
    ('paymentProvider', nullable(string_prop())),
    ('paymentProviderReference', nullable(string_prop())),
    ('escalated', prop('boolean')),
    ('flagged', prop('boolean')),
], ['id', 'paymentId', 'orderId', 'amount', 'currency', 'mode', 'status', 'reason',
    'origin', 'createdAt', 'updatedAt', 'escalated', 'flagged'])

schemas['AdminPaymentSummaryResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('orderId', prop('integer', format='int64')),
    ('orderNumber', string_prop()),
    ('customerEmail', nullable(string_prop())),
    ('provider', string_prop(example='FAKE')),
    ('providerReference', string_prop()),
    ('status', string_prop(enum=['PENDING', 'PAID', 'FAILED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED', 'CHARGEBACK'])),
    ('amount', string_prop()),
    ('currency', string_prop(example='LKR')),
    ('methodDetail', nullable(string_prop())),
    ('failureCode', nullable(string_prop())),
    ('failureMessage', nullable(string_prop())),
    ('paidAt', nullable(string_prop(format='date-time'))),
    ('refundedAt', nullable(string_prop(format='date-time'))),
    ('createdAt', string_prop(format='date-time')),
    ('updatedAt', string_prop(format='date-time')),
    ('stuck', prop('boolean', description='PENDING older than 5 minutes or REFUND_PENDING older than 24 hours')),
    ('refundPending', prop('boolean')),
    ('chargeback', prop('boolean')),
], ['id', 'orderId', 'provider', 'providerReference', 'status', 'amount', 'currency',
    'createdAt', 'updatedAt', 'stuck', 'refundPending', 'chargeback'])

schemas['AdminOrderSnapshotResponse'] = obj([
    ('orderId', prop('integer', format='int64')),
    ('orderNumber', string_prop()),
    ('userId', prop('integer', format='int64')),
    ('status', string_prop()),
    ('paymentMethod', string_prop(enum=['COD', 'ONLINE'])),
    ('currency', string_prop()),
    ('grandTotal', string_prop()),
    ('placedAt', string_prop(format='date-time')),
    ('confirmedAt', nullable(string_prop(format='date-time'))),
    ('shippedAt', nullable(string_prop(format='date-time'))),
    ('deliveredAt', nullable(string_prop(format='date-time'))),
    ('cancelledAt', nullable(string_prop(format='date-time'))),
    ('cancellationReason', nullable(string_prop())),
    ('customerEmail', nullable(string_prop())),
    ('customerName', nullable(string_prop())),
], ['orderId', 'orderNumber', 'userId', 'status', 'paymentMethod', 'currency',
    'grandTotal', 'placedAt'])

schemas['PaymentEventResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('provider', string_prop()),
    ('providerEventId', nullable(string_prop())),
    ('eventType', string_prop()),
    ('signatureVerified', prop('boolean')),
    ('processingResult', nullable(string_prop())),
    ('payload', nullable(string_prop(description='Sanitised event payload without secrets or card data'))),
    ('receivedAt', string_prop(format='date-time')),
    ('processedAt', nullable(string_prop(format='date-time'))),
], ['id', 'provider', 'eventType', 'signatureVerified', 'receivedAt'])

schemas['AdminPaymentDetailResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('orderId', prop('integer', format='int64')),
    ('provider', string_prop(example='FAKE')),
    ('providerReference', string_prop()),
    ('status', string_prop(enum=['PENDING', 'PAID', 'FAILED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED', 'CHARGEBACK'])),
    ('amount', string_prop()),
    ('currency', string_prop(example='LKR')),
    ('methodDetail', nullable(string_prop())),
    ('redirectUrl', nullable(string_prop())),
    ('failureCode', nullable(string_prop())),
    ('failureMessage', nullable(string_prop())),
    ('providerRefundReference', nullable(string_prop())),
    ('paidAt', nullable(string_prop(format='date-time'))),
    ('refundedAt', nullable(string_prop(format='date-time'))),
    ('createdAt', string_prop(format='date-time')),
    ('updatedAt', string_prop(format='date-time')),
    ('stuck', prop('boolean')),
    ('refundPending', prop('boolean')),
    ('chargeback', prop('boolean')),
    ('order', nullable(ref('AdminOrderSnapshotResponse'))),
    ('attempts', arr(ref('PaymentSummaryResponse'))),
    ('events', arr(ref('PaymentEventResponse'))),
    ('refunds', arr(ref('RefundSummaryResponse'))),
], ['id', 'orderId', 'provider', 'providerReference', 'status', 'amount', 'currency',
    'createdAt', 'updatedAt', 'stuck', 'refundPending', 'chargeback', 'order', 'attempts', 'events', 'refunds'])

schemas['AdminRefundAuditResponse'] = obj([
    ('id', prop('integer', format='int64')),
    ('action', string_prop()),
    ('actorUserId', nullable(prop('integer', format='int64'))),
    ('actorEmail', nullable(string_prop())),
    ('detail', nullable(string_prop())),
    ('createdAt', string_prop(format='date-time')),
], ['id', 'action', 'createdAt'])

schemas['AdminRefundDetailResponse'] = obj([
    ('refund', ref('RefundSummaryResponse')),
    ('payment', nullable(ref('PaymentSummaryResponse'))),
    ('order', nullable(ref('AdminOrderSnapshotResponse'))),
    ('history', arr(ref('AdminRefundAuditResponse'))),
], ['refund', 'payment', 'order', 'history'])

schemas['FakeGatewayRefundOutcomeRequest'] = obj([
    ('outcome', string_prop(enum=['ACCEPTED', 'CONFIRMED', 'REJECTED', 'TIMEOUT'])),
], ['outcome'])

schemas['FakeGatewayPaymentStatusRequest'] = obj([
    ('outcome', string_prop(enum=['PAID', 'FAILED', 'CANCELLED', 'PENDING'])),
], ['outcome'])

schemas['FakeGatewayControlResponse'] = obj([
    ('paymentReference', string_prop()),
    ('outcome', string_prop()),
    ('message', string_prop()),
], ['paymentReference', 'outcome', 'message'])

# Cart paths
paths['/api/v1/cart'] = OrderedDict([
    ('get', p3_op('Cart', "View the caller's cart with current prices and stock warnings", 'getCart',
        ['200', '401'], 'CartResponse', 'Server-recalculated cart')),
    ('delete', p3_op('Cart', "Clear the caller's cart", 'clearCart',
        ['204', '401'], success_desc='Cart cleared')),
])
paths['/api/v1/cart/items'] = OrderedDict([
    ('post', p3_op('Cart', 'Add or increment a variant in the cart (1-99)', 'addCartItem',
        ['200', '400', '401', '404', '409'], 'CartResponse', 'Updated server-recalculated cart',
        request_body=json_body('AddCartItemRequest'))),
])
paths['/api/v1/cart/items/{variantId}'] = OrderedDict([
    ('patch', p3_op('Cart', 'Set the quantity of a cart line', 'updateCartItem',
        ['200', '400', '401', '404', '409'], 'CartResponse', 'Updated server-recalculated cart',
        parameters=[path_param('variantId', 'Variant id', prop('integer', format='int64'))],
        request_body=json_body('UpdateCartItemRequest'))),
    ('delete', p3_op('Cart', 'Remove a cart line', 'removeCartItem',
        ['204', '401', '404'], success_desc='Line removed',
        parameters=[path_param('variantId', 'Variant id', prop('integer', format='int64'))])),
])

# Address paths
address_id_param = lambda: path_param('id', 'Address id', prop('integer', format='int64'))
paths['/api/v1/account/addresses'] = OrderedDict([
    ('get', p3_op('Account addresses', "List the caller's addresses", 'listAddresses',
        ['200', '401'], 'AddressResponse', 'Address book', success_array=True)),
    ('post', p3_op('Account addresses', 'Add a Sri Lankan address', 'createAddress',
        ['201', '400', '401'], 'AddressResponse', 'Created address',
        request_body=json_body('AddressRequest'))),
])
paths['/api/v1/account/addresses/{id}'] = OrderedDict([
    ('get', p3_op('Account addresses', "Get one of the caller's addresses", 'getAddress',
        ['200', '401', '404'], 'AddressResponse', 'Address', parameters=[address_id_param()])),
    ('put', p3_op('Account addresses', "Replace one of the caller's addresses", 'updateAddress',
        ['200', '400', '401', '404'], 'AddressResponse', 'Updated address',
        parameters=[address_id_param()], request_body=json_body('AddressRequest'))),
    ('delete', p3_op('Account addresses', 'Delete one of the addresses; order snapshots are unaffected', 'deleteAddress',
        ['204', '401', '404'], success_desc='Address deleted', parameters=[address_id_param()])),
])
paths['/api/v1/account/addresses/{id}/set-default'] = OrderedDict([
    ('post', p3_op('Account addresses', 'Atomically make this address the default shipping or billing address', 'setDefaultAddress',
        ['200', '400', '401', '404'], 'AddressResponse', 'Updated address',
        parameters=[address_id_param()], request_body=json_body('SetDefaultAddressRequest'))),
])

# Checkout and customer orders
paths['/api/v1/checkout/preview'] = OrderedDict([
    ('post', p3_op('Checkout', 'Preview checkout totals with configured flat shipping and zero tax', 'previewCheckout',
        ['200', '400', '401', '404', '409'], 'CheckoutPreviewResponse', 'Server-priced checkout preview',
        description='Re-prices cart lines from the database using the flat shipping fee and zero tax configured by the server. Address IDs must belong to the caller (404 otherwise). Items report OK, LOW_STOCK, INSUFFICIENT_STOCK or UNAVAILABLE; warnings lists only checkout-blocking issues, while LOW_STOCK is informational and never blocks placement.',
        request_body=json_body('CheckoutPreviewRequest'))),
])
paths['/api/v1/account/orders'] = OrderedDict([
    ('post', p3_op('Orders', 'Place an order from the cart with an Idempotency-Key header', 'placeOrder',
        ['201', '400', '401', '404', '409', '502'], 'OrderResponse', 'Created order (or replayed original result)',
        description='Requires Idempotency-Key. The key stores SHA-256 of canonical method + path + body: the same key and body replay the original result, a different body returns 409 IDEMPOTENCY_KEY_REUSED. Stock is reserved atomically and the cart is cleared when the order is created. COD orders with three open COD orders already return 409 TOO_MANY_OPEN_COD_ORDERS.',
        parameters=[header_param('Idempotency-Key', 'Client-generated per-checkout-attempt key')],
        request_body=json_body('PlaceOrderRequest'))),
    ('get', p3_op('Orders', "Paged history of the caller's own orders", 'listOrders',
        ['200', '400', '401'], success_page='OrderSummaryResponse', success_desc='Order history page',
        parameters=[
            query_param('status', 'Optional order status filter', string_prop(enum=['AWAITING_PAYMENT', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED'])),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
paths['/api/v1/account/orders/{orderNumber}'] = OrderedDict([
    ('get', p3_op('Orders', "Detail for one of the caller's own orders", 'getOrder',
        ['200', '401', '404'], 'OrderResponse', 'Order detail',
        parameters=[path_param('orderNumber', 'Readable order number', string_prop())])),
])
paths['/api/v1/account/orders/{orderNumber}/payments'] = OrderedDict([
    ('post', p3_op('Orders', 'Retry online payment while the reservation hold is still active', 'retryOrderPayment',
        ['201', '400', '401', '404', '409', '502'], 'PaymentRetryResponse', 'New payment attempt and redirect',
        description='Allowed only for an AWAITING_PAYMENT online order inside its stock reservation hold; otherwise 409 ORDER_NOT_PAYABLE. Requires Idempotency-Key.',
        parameters=[
            path_param('orderNumber', 'Readable order number', string_prop()),
            header_param('Idempotency-Key', 'Client-generated per-retry-attempt key'),
        ])),
])
paths['/api/v1/account/orders/{orderNumber}/cancel'] = OrderedDict([
    ('post', p3_op('Orders', 'Cancel an AWAITING_PAYMENT or PROCESSING order before shipment', 'cancelOrder',
        ['200', '400', '401', '404', '409'], 'OrderResponse', 'Cancelled order',
        description='AWAITING_PAYMENT and PROCESSING orders can be cancelled; a paid online PROCESSING order is cancelled, its reservation released and a CUSTOMER-origin refund (ORD-<paymentId>-CUSTOMER) started. SHIPPED, DELIVERED and already CANCELLED orders return 409 INVALID_STATE_TRANSITION. Reserved stock is released idempotently.',
        parameters=[path_param('orderNumber', 'Readable order number', string_prop())],
        request_body=OrderedDict([('required', False), ('content', {'application/json': {'schema': ref('CancelOrderRequest')}})]))),
])

# Admin orders (Phase 3 read queue/detail; Phase 4A fulfilment)
paths['/api/v1/admin/orders'] = OrderedDict([
    ('get', p3_op('Admin orders', 'Paged order queue (defaults to PROCESSING, oldest first)', 'adminListOrders',
        ['200', '400', '401', '403'], success_page='AdminOrderSummaryResponse', success_desc='Admin order queue page',
        description='status defaults to PROCESSING and accepts ALL; paymentMethod accepts COD, ONLINE or ALL; from/to accept an ISO-8601 instant or yyyy-MM-dd (UTC day boundaries); q matches order number or customer email; sort is newest, oldest (default) or total_desc.',
        parameters=[
            query_param('status', 'Order status filter (default PROCESSING; ALL for every status)'),
            query_param('paymentMethod', 'COD, ONLINE or ALL', string_prop(enum=['COD', 'ONLINE', 'ALL'])),
            query_param('from', 'Placed-at lower bound (ISO-8601 instant or yyyy-MM-dd)'),
            query_param('to', 'Placed-at upper bound (ISO-8601 instant or yyyy-MM-dd)'),
            query_param('q', 'Order number or customer email substring'),
            query_param('sort', 'newest, oldest (default) or total_desc', string_prop(enum=['newest', 'oldest', 'total_desc'])),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
admin_order_number_param = lambda: path_param('orderNumber', 'Readable order number', string_prop())
paths['/api/v1/admin/orders/{orderNumber}'] = OrderedDict([
    ('get', p3_op('Admin orders', 'Full order detail with customer, items, addresses, payments, refunds, history and stock movements', 'adminGetOrder',
        ['200', '401', '403', '404'], 'AdminOrderDetailResponse', 'Admin order detail',
        parameters=[admin_order_number_param()])),
])
paths['/api/v1/admin/orders/{orderNumber}/ship'] = OrderedDict([
    ('post', p3_op('Admin orders', 'Ship a PROCESSING order and convert reservations to SALE movements', 'adminShipOrder',
        ['200', '400', '401', '403', '404', '409'], 'AdminOrderDetailResponse', 'Shipped order detail',
        description='PROCESSING -> SHIPPED. Requires carrier and trackingNumber, optional trackingUrl. Converts each reserved line to SALE atomically and appends status history, audit and ORDER_SHIPPED outbox rows. Replaying identical tracking details is idempotent; an expired or released reservation returns 409 INVALID_STATE_TRANSITION.',
        parameters=[admin_order_number_param()], request_body=json_body('ShipOrderRequest'))),
])
paths['/api/v1/admin/orders/{orderNumber}/deliver'] = OrderedDict([
    ('post', p3_op('Admin orders', 'Deliver a SHIPPED order; COD requires codCollected=true', 'adminDeliverOrder',
        ['200', '400', '401', '403', '404', '409'], 'AdminOrderDetailResponse', 'Delivered order detail',
        description='SHIPPED -> DELIVERED. A COD order requires codCollected=true and marks its COD payment PAID with paid_at; an online order must already have a PAID payment. Inline errors: 400 VALIDATION_FAILED when COD cash collection is not confirmed.',
        parameters=[admin_order_number_param()],
        request_body=OrderedDict([('required', False), ('content', {'application/json': {'schema': ref('DeliverOrderRequest')}})]))),
])
paths['/api/v1/admin/orders/{orderNumber}/cancel'] = OrderedDict([
    ('post', p3_op('Admin orders', 'Cancel an order before shipment (or record a refused COD parcel) and start a refund when paid online', 'adminCancelOrder',
        ['200', '400', '401', '403', '404', '409'], 'AdminOrderDetailResponse', 'Cancelled order detail',
        description='Allowed from AWAITING_PAYMENT or PROCESSING with a required reason; releases the reservation and cancels an unpaid COD payment. A paid online payment starts an ADMIN-origin refund (ORD-<paymentId>-ADMIN) through the gateway after commit. Exception recorded in docs/phase-notes/phase-4a.md: a refused COD parcel already SHIPPED is cancelled with RETURN movements only when refusedCod=true is explicit; without it SHIPPED and DELIVERED orders return 409 so concurrent ship and cancel have exactly one winner.',
        parameters=[admin_order_number_param()], request_body=json_body('AdminCancelOrderRequest'))),
])

# Public payment capability configuration
paths['/api/v1/payments/config'] = OrderedDict([
    ('get', p3_op('Payments', 'Report whether the fake payment gateway simulator is active', 'getPaymentConfig',
        ['200'], 'PaymentConfigResponse', 'Payment capability flags',
        description='Public capability flag used by the storefront to hide /fake-gateway unless the active adapter is the local fake. No secrets are exposed.',
        public=True)),
])

# Admin payments and refunds (Phase 4A)
paths['/api/v1/admin/payments'] = OrderedDict([
    ('get', p3_op('Admin payments', 'Paged payment monitoring with stuck and refund-pending flags', 'adminListPayments',
        ['200', '400', '401', '403'], success_page='AdminPaymentSummaryResponse', success_desc='Admin payment page',
        description='Filters status, provider (FAKE/PayHere), from/to (ISO-8601 instant or yyyy-MM-dd UTC), q (provider reference or order number substring), stuck (PENDING older than 5 minutes or REFUND_PENDING older than 24 hours) and refundPending (alias refund-pending; status REFUND_PENDING).',
        parameters=[
            query_param('status', 'Payment status filter', string_prop(enum=['PENDING', 'PAID', 'FAILED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED', 'CHARGEBACK'])),
            query_param('provider', 'Payment provider filter'),
            query_param('from', 'Created-at lower bound (ISO-8601 instant or yyyy-MM-dd)'),
            query_param('to', 'Created-at upper bound (ISO-8601 instant or yyyy-MM-dd)'),
            query_param('q', 'Provider reference or order number substring'),
            query_param('stuck', 'Only stuck attempts (boolean)', prop('boolean')),
            query_param('refundPending', 'Only payments with status REFUND_PENDING (boolean)', prop('boolean')),
            query_param('refund-pending', 'Alias of refundPending (boolean)', prop('boolean')),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
paths['/api/v1/admin/payments/{id}'] = OrderedDict([
    ('get', p3_op('Admin payments', 'Payment detail with linked order summary, attempts, processed webhook events and refunds', 'adminGetPayment',
        ['200', '401', '403', '404'], 'AdminPaymentDetailResponse', 'Admin payment detail',
        parameters=[path_param('id', 'Payment attempt ID', prop('integer', format='int64'))])),
])
paths['/api/v1/admin/payments/{id}/refunds'] = OrderedDict([
    ('post', p3_op('Admin payments', 'Start a full refund for a PAID payment (requires Idempotency-Key; asynchronous 202)', 'adminRequestRefund',
        ['202', '400', '401', '403', '404', '409', '422', '502'], 'RefundSummaryResponse', 'Refund accepted for processing',
        description='Requires Idempotency-Key and a reason. Full refunds only: a requested amount below the payment amount returns 422 PARTIAL_REFUND_UNSUPPORTED. The same key with the same payload replays the original refund; the same key with a different payload returns 409 IDEMPOTENCY_KEY_REUSED. Card payments call the gateway refund after commit (API mode); other methods create a MANUAL_PENDING refund; an offline COD refund is recorded COMPLETED with a required note. An unavailable gateway returns 502 PAYMENT_PROVIDER_ERROR while the refund stays tracked.',
        parameters=[
            path_param('id', 'Payment attempt ID', prop('integer', format='int64')),
            header_param('Idempotency-Key', 'Client-generated per-refund-attempt key (generated when the dialog opens and reused on retry)'),
        ],
        request_body=json_body('CreateRefundRequest'))),
])
paths['/api/v1/admin/refunds'] = OrderedDict([
    ('get', p3_op('Admin refunds', 'Paged refund list; filters status, mode, from, to', 'adminListRefunds',
        ['200', '400', '401', '403'], success_page='RefundSummaryResponse', success_desc='Admin refund page',
        description='Filters status (REQUESTED, PROCESSING, MANUAL_PENDING, COMPLETED, FAILED, CANCELLED), mode (API, MANUAL) and created-at range from/to (ISO-8601 instant or yyyy-MM-dd UTC).',
        parameters=[
            query_param('status', 'Refund status filter', string_prop(enum=['REQUESTED', 'PROCESSING', 'MANUAL_PENDING', 'COMPLETED', 'FAILED', 'CANCELLED'])),
            query_param('mode', 'Refund mode filter', string_prop(enum=['API', 'MANUAL'])),
            query_param('from', 'Created-at lower bound (ISO-8601 instant or yyyy-MM-dd)'),
            query_param('to', 'Created-at upper bound (ISO-8601 instant or yyyy-MM-dd)'),
            query_param('page', '1-based page number', prop('integer', format='int32', minimum=1, default=1)),
            query_param('pageSize', 'Items per page (1-100)', prop('integer', format='int32', minimum=1, maximum=100, default=20)),
        ])),
])
paths['/api/v1/admin/refunds/{id}'] = OrderedDict([
    ('get', p3_op('Admin refunds', 'Refund detail with payment, order, provider reference and confirmation history', 'adminGetRefund',
        ['200', '401', '403', '404'], 'AdminRefundDetailResponse', 'Admin refund detail',
        parameters=[path_param('id', 'Refund ID', prop('integer', format='int64'))])),
])
paths['/api/v1/admin/refunds/{id}/confirm'] = OrderedDict([
    ('post', p3_op('Admin refunds', 'Confirm that the money has gone back', 'adminConfirmRefund',
        ['200', '400', '401', '403', '404', '409'], 'RefundSummaryResponse', 'Completed refund',
        description='PROCESSING (API) or MANUAL_PENDING refund -> COMPLETED and payment REFUND_PENDING -> REFUNDED. Appends REFUND_CONFIRMED audit and REFUND_COMPLETED outbox rows. Repeating the confirmation returns 409 INVALID_STATE_TRANSITION and never applies twice.',
        parameters=[path_param('id', 'Refund ID', prop('integer', format='int64'))],
        request_body=OrderedDict([('required', False), ('content', {'application/json': {'schema': ref('RefundNoteRequest')}})]))),
])
paths['/api/v1/admin/refunds/{id}/cancel'] = OrderedDict([
    ('post', p3_op('Admin refunds', 'Withdraw a refund that has not executed yet', 'adminCancelRefund',
        ['200', '400', '401', '403', '404', '409'], 'RefundSummaryResponse', 'Cancelled refund',
        description='REQUESTED or MANUAL_PENDING refund -> CANCELLED and payment REFUND_PENDING -> PAID.',
        parameters=[path_param('id', 'Refund ID', prop('integer', format='int64'))],
        request_body=OrderedDict([('required', False), ('content', {'application/json': {'schema': ref('RefundNoteRequest')}})]))),
])

# Local fake gateway simulator
paths['/api/v1/fake-gateway/checkout/{paymentReference}/simulate'] = OrderedDict([
    ('post', p3_op('Fake gateway', "Post a signed fake gateway notification for the caller's payment attempt", 'simulateFakeGateway',
        ['200', '400', '401', '404', '409'], 'FakeGatewaySimulationResponse', 'Simulation outcome',
        description='Active only when the fake payment adapter is selected. Verifies ownership of the payment reference, builds a signed form-encoded PayHere-shaped notification (SUCCESS maps to status_code 2, FAILED to -2, CANCELLED to -1) and processes it through the webhook pipeline.',
        parameters=[path_param('paymentReference', 'Provider payment reference', string_prop())],
        request_body=json_body('FakeGatewaySimulationRequest'))),
])
paths['/api/v1/fake-gateway/refunds/{paymentReference}/outcome'] = OrderedDict([
    ('post', p3_op('Fake gateway', 'Admin demo control: script the next fake refund outcome', 'scriptFakeRefundOutcome',
        ['200', '400', '401', '403', '404'], 'FakeGatewayControlResponse', 'Refund outcome scripted',
        description='Admin-only, active only for the fake adapter. Scripts the next fake refund call for the reference: ACCEPTED (default, leaves the refund PROCESSING), CONFIRMED (settles immediately to REFUNDED), REJECTED (refund FAILED and payment returns PAID) or TIMEOUT (refund PROCESSING with providerStatus TIMEOUT and payment stays REFUND_PENDING, flagged).',
        parameters=[path_param('paymentReference', 'Provider payment reference', string_prop())],
        request_body=json_body('FakeGatewayRefundOutcomeRequest'))),
])
paths['/api/v1/fake-gateway/refunds/{paymentReference}/confirm'] = OrderedDict([
    ('post', p3_op('Fake gateway', 'Admin demo control: mark an accepted fake refund as settled at the provider', 'confirmFakeRefund',
        ['200', '401', '403', '404'], 'FakeGatewayControlResponse', 'Refund marked REFUNDED',
        description='Admin-only. Marks the fake provider refund REFUNDED so fetchStatus reports REFUNDED to the refund follow-up job.',
        parameters=[path_param('paymentReference', 'Provider payment reference', string_prop())])),
])
paths['/api/v1/fake-gateway/payments/{paymentReference}/status'] = OrderedDict([
    ('post', p3_op('Fake gateway', 'Admin demo control: script the next fake fetchStatus response for a payment', 'scriptFakePaymentStatus',
        ['200', '400', '401', '403', '404'], 'FakeGatewayControlResponse', 'Payment status scripted',
        description='Admin-only. Scripts what the fake fetchStatus adapter returns to the pending-payment sweep (PAID, FAILED, CANCELLED or PENDING).',
        parameters=[path_param('paymentReference', 'Provider payment reference', string_prop())],
        request_body=json_body('FakeGatewayPaymentStatusRequest'))),
])

# Payment webhook (public, raw form-encoded body)
paths['/api/v1/webhooks/payments/{provider}'] = OrderedDict([
    ('post', p3_op('Payment webhooks', 'Receive a gateway notification for the named provider (form-encoded raw body)', 'receivePaymentWebhook',
        ['200', '400', '404'], 'WebhookAckResponse', 'Notification acknowledged or duplicate ignored',
        description='Public endpoint accepting application/x-www-form-urlencoded or raw form data. The adapter verifies md5sig over the exact raw body, deduplicates by provider event digest, validates merchant_id, amount and currency, and applies state-guarded payment and order transitions. Invalid signatures return 400 INVALID_SIGNATURE; unknown providers return 404 RESOURCE_NOT_FOUND.',
        public=True)),
])

# Keep paths sorted for stable diffs.
doc['paths'] = OrderedDict(sorted(doc['paths'].items()))

with open(DOC, 'w', encoding='utf-8', newline='\n') as fh:
    json.dump(doc, fh, indent=2, ensure_ascii=False)
    fh.write('\n')

print('paths:', len(doc['paths']), 'operations:', sum(len(v) for v in doc['paths'].values()), 'schemas:', len(doc['components']['schemas']))
