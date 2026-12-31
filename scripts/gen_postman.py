import json
from collections import OrderedDict

COL = 'docs/postman/Couzy-Drezz.postman_collection.json'
with open(COL, encoding='utf-8') as fh:
    col = json.load(fh, object_pairs_hook=OrderedDict)

ADMIN_HEADER = {'key': 'Authorization', 'value': 'Bearer {{accessToken}}'}
JSON_HEADER = {'key': 'Content-Type', 'value': 'application/json'}


def url(path, query=None, raw_suffix=None):
    parts = [p for p in path.strip('/').split('/') if p]
    raw = '{{baseUrl}}/api/v1/' + '/'.join(parts)
    u = OrderedDict([('raw', raw), ('host', ['{{baseUrl}}']), ('path', ['api', 'v1'] + parts)])
    if query:
        u['raw'] = raw + '?' + '&'.join(f"{k}={v}" for k, v in query)
        u['query'] = [OrderedDict([('key', k), ('value', v)]) for k, v in query]
    return u


def example(name, code, body, content_type='application/json'):
    status_map = {200: 'OK', 201: 'Created', 202: 'Accepted', 204: 'No Content', 400: 'Bad Request',
                  401: 'Unauthorized', 403: 'Forbidden', 404: 'Not Found', 409: 'Conflict',
                  422: 'Unprocessable Entity', 502: 'Bad Gateway'}
    return OrderedDict([
        ('name', name),
        ('originalRequest', OrderedDict([('method', 'GET'), ('header', []), ('url', url(''))])),
        ('status', status_map.get(code, 'OK')),
        ('code', code),
        ('_postman_previewlanguage', 'json'),
        ('header', [{'key': 'Content-Type', 'value': content_type}]),
        ('cookie', []),
        ('body', body if isinstance(body, str) else json.dumps(body, indent=2)),
    ])


def request_item(name, method, path, query=None, admin=False, body=None, form=None,
                 tests=None, examples=None, description=None):
    headers = []
    req_body = None
    if admin:
        headers.append(ADMIN_HEADER)
    if body is not None:
        headers.append(JSON_HEADER)
        req_body = OrderedDict([('mode', 'raw'), ('raw', json.dumps(body, indent=2))])
    if form is not None:
        req_body = OrderedDict([('mode', 'formdata'), ('formdata', form)])
    request = OrderedDict()
    request['method'] = method
    if description:
        request['description'] = description
    request['header'] = headers
    request['url'] = url(path, query)
    if req_body is not None:
        request['body'] = req_body

    item = OrderedDict()
    item['name'] = name
    item['event'] = [OrderedDict([
        ('listen', 'test'),
        ('script', OrderedDict([('type', 'text/javascript'), ('exec', tests or [])])),
    ])]
    item['request'] = request
    responses = []
    for ex_name, code, ex_body, ex_ct in (examples or []):
        ex = example(ex_name, code, ex_body, ex_ct)
        ex['originalRequest'] = json.loads(json.dumps(request))
        responses.append(ex)
    item['response'] = responses
    return item


def admin(name, method, path, query=None, body=None, form=None, tests=None, examples=None, description=None):
    return request_item(name, method, path, query=query, admin=True, body=body, form=form,
                        tests=tests, examples=examples, description=description)


def pub(name, method, path, query=None, tests=None, examples=None, description=None):
    return request_item(name, method, path, query=query, tests=tests, examples=examples,
                        description=description)


def js(*lines):
    return list(lines)


CATEGORY_TREE = [{
    'id': 3, 'name': 'Women', 'slug': 'women', 'description': 'Considered pieces for every day.',
    'imageUrl': None, 'displayOrder': 0, 'isActive': True, 'children': [{
        'id': 4, 'name': 'Dresses', 'slug': 'women-dresses', 'description': None,
        'imageUrl': None, 'displayOrder': 0, 'isActive': True, 'children': [],
    }],
}]
CATEGORY_TREE_TEST = js(
    "pm.test('status is 200 OK', function () {",
    "  pm.response.to.have.status(200);",
    "});",
    "const body = pm.response.json();",
    "pm.test('returns active navigation categories', function () {",
    "  pm.expect(body).to.be.an('array').and.not.empty;",
    "  pm.expect(body[0]).to.include.all.keys('id', 'name', 'slug', 'children');",
    "  pm.expect(body[0].isActive).to.eql(true);",
    "});",
    "pm.environment.set('categoryId', String(body[0].id));",
    "pm.environment.set('categorySlug', body[0].slug);",
)
CATEGORY_DETAIL = {
    'id': 3, 'name': 'Women', 'slug': 'women', 'description': 'Considered pieces for every day.',
    'imageUrl': None, 'displayOrder': 0, 'isActive': True,
    'breadcrumb': [{'id': 3, 'name': 'Women', 'slug': 'women'}],
    'children': CATEGORY_TREE[0]['children'],
}
CATEGORY_DETAIL_TEST = js(
    "pm.test('status is 200 OK', function () {",
    "  pm.response.to.have.status(200);",
    "});",
    "const body = pm.response.json();",
    "pm.test('returns breadcrumb and children', function () {",
    "  pm.expect(body.slug).to.be.a('string').and.not.empty;",
    "  pm.expect(body.breadcrumb).to.be.an('array').and.not.empty;",
    "  pm.expect(body.breadcrumb[body.breadcrumb.length - 1].slug).to.eql(body.slug);",
    "  pm.expect(body.children).to.be.an('array');",
    "});",
)
FILTERS = {
    'colors': [{'id': 1, 'name': 'Blush', 'slug': 'blush', 'hexCode': '#F4C7C3'}],
    'sizes': [{'id': 1, 'code': 'M', 'label': 'Medium'}],
}
FILTERS_TEST = js(
    "pm.test('status is 200 OK', function () {",
    "  pm.response.to.have.status(200);",
    "});",
    "const body = pm.response.json();",
    "pm.test('returns active colours with hex codes and sizes', function () {",
    "  pm.expect(body.colors).to.be.an('array');",
    "  pm.expect(body.sizes).to.be.an('array');",
    "  if (body.colors.length > 0) {",
    "    pm.expect(body.colors[0]).to.include.all.keys('name', 'slug', 'hexCode');",
    "    pm.expect(body.colors[0].hexCode).to.match(/^#[0-9A-Fa-f]{6}$/);",
    "  }",
    "});",
)
CARD = {
    'id': 10, 'name': 'Aria Linen Dress', 'slug': 'aria-linen-dress', 'basePrice': '8900.00',
    'currency': 'LKR', 'priceFrom': '8900.00', 'primaryImage': '/api/v1/media/products/10/abcdef0123456789abcdef0123456789.png',
    'primaryImageAlt': 'Aria Linen Dress in Blush', 'hoverImage': None, 'hoverImageAlt': None,
    'colors': [{'colorId': 1, 'name': 'Blush', 'slug': 'blush', 'hexCode': '#F4C7C3'}],
    'ratingAverage': 0, 'reviewCount': 0, 'inStock': True, 'isFeatured': True,
}
PRODUCT_LIST_EXAMPLE = {'items': [CARD], 'page': 1, 'pageSize': 12, 'totalItems': 1, 'totalPages': 1}
PRODUCT_LIST_TEST = js(
    "pm.test('status is 200 OK', function () {",
    "  pm.response.to.have.status(200);",
    "});",
    "const body = pm.response.json();",
    "pm.test('returns the page envelope with product cards', function () {",
    "  pm.expect(body).to.include.all.keys('items', 'page', 'pageSize', 'totalItems', 'totalPages');",
    "  pm.expect(body.page).to.eql(1);",
    "  pm.expect(body.items).to.be.an('array');",
    "  if (body.items.length > 0) {",
    "    const card = body.items[0];",
    "    pm.expect(card).to.include.all.keys('id', 'name', 'slug', 'basePrice', 'priceFrom', 'colors', 'inStock');",
    "    pm.expect(card.basePrice).to.be.a('string');",
    "    pm.expect(card.colors).to.be.an('array');",
    "  }",
    "});",
)
PRODUCT_DETAIL_EXAMPLE = {
    'id': 10, 'name': 'Postman Dress 1700000000', 'slug': 'postman-dress-1700000000',
    'shortDescription': 'A test piece from the Postman collection.',
    'description': 'Full description for the Postman catalogue walkthrough.',
    'basePrice': '4900.00', 'currency': 'LKR',
    'category': {'id': 1, 'name': 'Postman Test', 'slug': 'postman-test-1700000000'},
    'ratingAverage': 0, 'reviewCount': 0, 'isFeatured': False,
    'images': [{'id': 1, 'url': '/api/v1/media/products/1/abcdef0123456789abcdef0123456789.png',
                'altText': 'Postman Dress front', 'productColorId': 1, 'displayOrder': 0, 'isPrimary': True}],
    'colors': [{
        'productColorId': 1, 'colorId': 1, 'name': 'Postman Rose', 'slug': 'postman-rose-1700000000',
        'hexCode': '#C97B84', 'galleryImageIds': [1],
        'sizes': [{'sizeId': 1, 'code': 'PM1700000000', 'label': 'Postman Size', 'variantId': 1,
                   'sku': 'PM-1700000000', 'price': '5500.00', 'availableQuantity': 3,
                   'inStock': True, 'lowStockThreshold': 5, 'lowStock': True}],
    }],
}
PRODUCT_DETAIL_TEST = js(
    "pm.test('status is 200 OK', function () {",
    "  pm.response.to.have.status(200);",
    "});",
    "const body = pm.response.json();",
    "pm.test('returns colours with galleries and variant-level prices', function () {",
    "  pm.expect(body).to.include.all.keys('id', 'name', 'slug', 'basePrice', 'currency', 'category', 'images', 'colors');",
    "  pm.expect(body.basePrice).to.be.a('string');",
    "  pm.expect(body.colors).to.be.an('array');",
    "  body.colors.forEach(function (color) {",
    "    pm.expect(color).to.include.all.keys('productColorId', 'hexCode', 'galleryImageIds', 'sizes');",
    "    color.sizes.forEach(function (size) {",
    "      pm.expect(size.price).to.be.a('string');",
    "      pm.expect(size).to.include.all.keys('variantId', 'inStock', 'availableQuantity');",
    "    });",
    "  });",
    "});",
    "pm.environment.set('productViewedSlug', body.slug);",
)
ADMIN_CAT = {
    'id': 12, 'parentId': None, 'name': 'Postman Test', 'slug': 'postman-test-1700000000',
    'description': 'Created by the Postman catalogue walkthrough.', 'imageKey': None,
    'imageUrl': None, 'displayOrder': 10, 'isActive': True, 'children': [],
}
ADMIN_COLOR = {'id': 12, 'name': 'Postman Rose', 'slug': 'postman-rose-1700000000',
               'hexCode': '#C97B84', 'isActive': True}
ADMIN_SIZE = {'id': 12, 'code': 'PM1700000000', 'label': 'Postman Size',
              'displayOrder': 90, 'isActive': True}
ADMIN_PRODUCT = {
    'id': 10, 'name': 'Postman Dress 1700000000', 'slug': 'postman-dress-1700000000',
    'categoryId': 12, 'categoryName': 'Postman Test', 'categorySlug': 'postman-test-1700000000',
    'shortDescription': 'A test piece from the Postman collection.',
    'description': 'Full description for the Postman catalogue walkthrough.',
    'basePrice': '4900.00', 'currency': 'LKR', 'status': 'DRAFT', 'isFeatured': False,
    'ratingAverage': 0, 'reviewCount': 0, 'version': 0,
    'createdAt': '2026-12-25T05:00:00Z', 'updatedAt': '2026-12-25T05:00:00Z',
    'images': [], 'colors': [], 'variants': [],
}
ADMIN_PRODUCT_COLOR = {'productColorId': 1, 'colorId': 12, 'name': 'Postman Rose',
                       'slug': 'postman-rose-1700000000', 'hexCode': '#C97B84',
                       'displayOrder': 1, 'isActive': True}
INVENTORY_SNAPSHOT = {'quantityOnHand': 3, 'quantityReserved': 0, 'availableQuantity': 3,
                      'lowStockThreshold': 5, 'lowStock': True, 'version': 0}
ADMIN_VARIANT = {
    'variantId': 1, 'productColorId': 1, 'sizeId': 12, 'sizeCode': 'PM1700000000',
    'sizeLabel': 'Postman Size', 'sku': 'PM-1700000000', 'priceOverride': '5200.00',
    'effectivePrice': '5200.00', 'isActive': True, 'version': 0, 'inventory': INVENTORY_SNAPSHOT,
}
ADMIN_IMAGE = {'id': 1, 'url': '/api/v1/media/products/10/abcdef0123456789abcdef0123456789.png',
               'altText': 'Postman Dress front', 'productColorId': 1, 'displayOrder': 0,
               'isPrimary': True}
INVENTORY_VIEW = {
    'variantId': 1, 'productId': 10, 'productName': 'Postman Dress 1700000000',
    'productSlug': 'postman-dress-1700000000', 'sku': 'PM-1700000000',
    'colorName': 'Postman Rose', 'sizeLabel': 'Postman Size',
    'quantityOnHand': 5, 'quantityReserved': 0, 'availableQuantity': 5,
    'lowStockThreshold': 5, 'lowStock': True, 'version': 0, 'updatedAt': '2026-12-25T05:05:00Z',
}
MOVEMENT = {'id': 2, 'variantId': 1, 'orderId': None, 'type': 'STOCK_IN', 'onHandDelta': 2,
            'reservedDelta': 0, 'reason': 'Postman restock', 'actorUserId': 7,
            'createdAt': '2026-12-25T05:05:00Z'}

# ---- Build Catalogue folder (public + admin) ----
catalogue = []

catalogue.append(pub(
    'Get category tree', 'GET', 'categories',
    tests=CATEGORY_TREE_TEST,
    examples=[('200 OK', 200, CATEGORY_TREE, 'application/json')],
))
catalogue.append(pub(
    'Get category detail', 'GET', 'categories/{{categorySlug}}',
    tests=CATEGORY_DETAIL_TEST,
    examples=[('200 OK', 200, CATEGORY_DETAIL, 'application/json')],
))
catalogue.append(pub(
    'Get catalog filters', 'GET', 'catalog/filters',
    tests=FILTERS_TEST,
    examples=[('200 OK', 200, FILTERS, 'application/json')],
))
catalogue.append(pub(
    'List product cards', 'GET', 'products',
    query=[('category', '{{categorySlug}}'), ('page', '1'), ('pageSize', '12')],
    tests=PRODUCT_LIST_TEST,
    examples=[('200 OK', 200, PRODUCT_LIST_EXAMPLE, 'application/json')],
))

# Admin categories
catalogue.append(admin(
    'Admin list categories', 'GET', 'admin/categories',
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the full admin category tree', function () {",
        "  pm.expect(body).to.be.an('array');",
        "  if (body.length > 0) { pm.expect(body[0]).to.include.all.keys('id', 'name', 'slug', 'isActive', 'children'); }",
        "});",
    ),
    examples=[('200 OK', 200, [ADMIN_CAT], 'application/json')],
))
catalogue.append(admin(
    'Admin create category', 'POST', 'admin/categories',
    body={
        'name': 'Postman Test', 'slug': 'postman-test-{{$timestamp}}',
        'description': 'Created by the Postman catalogue walkthrough.',
        'parentId': None, 'displayOrder': 10, 'isActive': True,
    },
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the created category and Location header', function () {",
        "  pm.expect(body.id).to.be.a('number');",
        "  pm.expect(body.name).to.eql('Postman Test');",
        "  pm.expect(pm.response.headers.get('Location')).to.include('/api/v1/admin/categories/' + body.id);",
        "});",
        "pm.environment.set('categoryId', String(body.id));",
        "pm.environment.set('categorySlug', body.slug);",
    ),
    examples=[('201 Created', 201, ADMIN_CAT, 'application/json')],
))
catalogue.append(admin(
    'Admin create throwaway category', 'POST', 'admin/categories',
    body={
        'name': 'Postman Unused', 'slug': 'postman-unused-{{$timestamp}}',
        'description': 'Deleted by the next request.', 'parentId': None,
        'displayOrder': 20, 'isActive': True,
    },
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.environment.set('unusedCategoryId', String(body.id));",
    ),
    examples=[('201 Created', 201, dict(ADMIN_CAT, name='Postman Unused', slug='postman-unused-1700000000'), 'application/json')],
))
catalogue.append(admin(
    'Admin update category', 'PUT', 'admin/categories/{{categoryId}}',
    body={
        'name': 'Postman Test Updated', 'slug': '{{categorySlug}}',
        'description': 'Updated by the Postman catalogue walkthrough.',
        'parentId': None, 'displayOrder': 11, 'isActive': True,
    },
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('persists updated fields', function () {",
        "  pm.expect(body.name).to.eql('Postman Test Updated');",
        "  pm.expect(body.displayOrder).to.eql(11);",
        "});",
        "pm.environment.set('categoryName', body.name);",
    ),
    examples=[('200 OK', 200, dict(ADMIN_CAT, name='Postman Test Updated', displayOrder=11), 'application/json')],
))
catalogue.append(admin(
    'Admin delete unused category', 'DELETE', 'admin/categories/{{unusedCategoryId}}',
    tests=js(
        "pm.test('status is 204 No Content', function () {", "  pm.response.to.have.status(204);", "});",
    ),
    examples=[('204 No Content', 204, '', 'text/plain')],
))

# Admin colours
catalogue.append(admin(
    'Admin list colors', 'GET', 'admin/colors',
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns colours including hex codes', function () {",
        "  pm.expect(body).to.be.an('array');",
        "  if (body.length > 0) { pm.expect(body[0]).to.include.all.keys('id', 'name', 'slug', 'hexCode', 'isActive'); }",
        "});",
    ),
    examples=[('200 OK', 200, [ADMIN_COLOR], 'application/json')],
))
catalogue.append(admin(
    'Admin create color', 'POST', 'admin/colors',
    body={'name': 'Postman Rose', 'slug': 'postman-rose-{{$timestamp}}', 'hexCode': '#C97B84', 'isActive': True},
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the created colour', function () {",
        "  pm.expect(body.hexCode).to.eql('#C97B84');",
        "  pm.expect(body.isActive).to.eql(true);",
        "});",
        "pm.environment.set('colorId', String(body.id));",
        "pm.environment.set('colorSlug', body.slug);",
    ),
    examples=[('201 Created', 201, ADMIN_COLOR, 'application/json')],
))
catalogue.append(admin(
    'Admin create throwaway color', 'POST', 'admin/colors',
    body={'name': 'Postman Unused Rose', 'slug': 'postman-unused-rose-{{$timestamp}}', 'hexCode': '#CCCCCC', 'isActive': True},
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "pm.environment.set('unusedColorId', String(pm.response.json().id));",
    ),
    examples=[('201 Created', 201, dict(ADMIN_COLOR, name='Postman Unused Rose', slug='postman-unused-rose-1700000000', hexCode='#CCCCCC'), 'application/json')],
))
catalogue.append(admin(
    'Admin update color', 'PUT', 'admin/colors/{{colorId}}',
    body={'name': 'Postman Rose', 'slug': '{{colorSlug}}', 'hexCode': '#B86B77', 'isActive': True},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('persists the new hex code', function () {",
        "  pm.expect(body.hexCode).to.eql('#B86B77');",
        "});",
    ),
    examples=[('200 OK', 200, dict(ADMIN_COLOR, hexCode='#B86B77'), 'application/json')],
))
catalogue.append(admin(
    'Admin delete unused color', 'DELETE', 'admin/colors/{{unusedColorId}}',
    tests=js("pm.test('status is 204 No Content', function () {", "  pm.response.to.have.status(204);", "});"),
    examples=[('204 No Content', 204, '', 'text/plain')],
))

# Admin sizes
catalogue.append(admin(
    'Admin list sizes', 'GET', 'admin/sizes',
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns sizes', function () {",
        "  pm.expect(body).to.be.an('array');",
        "  if (body.length > 0) { pm.expect(body[0]).to.include.all.keys('id', 'code', 'label', 'displayOrder', 'isActive'); }",
        "});",
    ),
    examples=[('200 OK', 200, [ADMIN_SIZE], 'application/json')],
))
catalogue.append(admin(
    'Admin create size', 'POST', 'admin/sizes',
    body={'code': 'PM{{$timestamp}}', 'label': 'Postman Size', 'displayOrder': 90, 'isActive': True},
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the created size', function () {",
        "  pm.expect(body.label).to.eql('Postman Size');",
        "  pm.expect(body.isActive).to.eql(true);",
        "});",
        "pm.environment.set('sizeId', String(body.id));",
        "pm.environment.set('sizeCode', body.code);",
    ),
    examples=[('201 Created', 201, ADMIN_SIZE, 'application/json')],
))
catalogue.append(admin(
    'Admin create throwaway size', 'POST', 'admin/sizes',
    body={'code': 'PX{{$timestamp}}', 'label': 'Postman Unused Size', 'displayOrder': 95, 'isActive': True},
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "pm.environment.set('unusedSizeId', String(pm.response.json().id));",
    ),
    examples=[('201 Created', 201, dict(ADMIN_SIZE, code='PX1700000000', label='Postman Unused Size', displayOrder=95), 'application/json')],
))
catalogue.append(admin(
    'Admin update size', 'PUT', 'admin/sizes/{{sizeId}}',
    body={'label': 'Postman Size Updated', 'displayOrder': 91, 'isActive': True},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('persists label and display order', function () {",
        "  pm.expect(body.label).to.eql('Postman Size Updated');",
        "  pm.expect(body.displayOrder).to.eql(91);",
        "});",
        "pm.environment.set('sizeLabel', body.label);",
    ),
    examples=[('200 OK', 200, dict(ADMIN_SIZE, label='Postman Size Updated', displayOrder=91), 'application/json')],
))
catalogue.append(admin(
    'Admin delete unused size', 'DELETE', 'admin/sizes/{{unusedSizeId}}',
    tests=js("pm.test('status is 204 No Content', function () {", "  pm.response.to.have.status(204);", "});"),
    examples=[('204 No Content', 204, '', 'text/plain')],
))

# Admin products
catalogue.append(admin(
    'Admin list products', 'GET', 'admin/products',
    query=[('q', 'Postman'), ('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns paged admin summaries', function () {",
        "  pm.expect(body).to.include.all.keys('items', 'page', 'pageSize', 'totalItems', 'totalPages');",
        "  pm.expect(body.items).to.be.an('array');",
        "});",
    ),
    examples=[('200 OK', 200, {
        'items': [{
            'id': 10, 'name': 'Postman Dress 1700000000', 'slug': 'postman-dress-1700000000',
            'categoryId': 12, 'categoryName': 'Postman Test', 'status': 'DRAFT',
            'basePrice': '4900.00', 'priceFrom': '4900.00', 'currency': 'LKR', 'isFeatured': False,
            'variantCount': 0, 'primaryImage': None, 'primaryImageAlt': None, 'version': 0,
            'updatedAt': '2026-12-25T05:00:00Z',
        }], 'page': 1, 'pageSize': 20, 'totalItems': 1, 'totalPages': 1,
    }, 'application/json')],
))
catalogue.append(admin(
    'Admin create product draft', 'POST', 'admin/products',
    body={
        'name': 'Postman Dress', 'slug': 'postman-dress-{{$timestamp}}',
        'categoryId': '{{categoryId}}', 'shortDescription': 'A test piece from the Postman collection.',
        'description': 'Full description for the Postman catalogue walkthrough.',
        'basePrice': 4900.00, 'currency': 'LKR', 'isFeatured': False,
    },
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('creates the product in DRAFT', function () {",
        "  pm.expect(body.status).to.eql('DRAFT');",
        "  pm.expect(body.slug).to.be.a('string');",
        "  pm.expect(pm.response.headers.get('Location')).to.include('/api/v1/admin/products/' + body.id);",
        "});",
        "pm.environment.set('productId', String(body.id));",
        "pm.environment.set('productSlug', body.slug);",
        "pm.environment.set('productName', body.name);",
        "pm.environment.set('productVersion', String(body.version));",
        "pm.environment.set('productDescription', body.description);",
    ),
    examples=[('201 Created', 201, ADMIN_PRODUCT, 'application/json')],
))
catalogue.append(admin(
    'Admin create throwaway draft', 'POST', 'admin/products',
    body={
        'name': 'Postman Throwaway Draft', 'slug': 'postman-throwaway-{{$timestamp}}',
        'categoryId': '{{categoryId}}', 'description': 'Deleted by the safe delete request.',
        'basePrice': 1000.00, 'currency': 'LKR', 'isFeatured': False,
    },
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "pm.environment.set('draftProductId', String(pm.response.json().id));",
    ),
    examples=[('201 Created', 201, dict(ADMIN_PRODUCT, id=11, name='Postman Throwaway Draft',
                                        slug='postman-throwaway-1700000000', basePrice='1000.00'), 'application/json')],
))
catalogue.append(admin(
    'Admin get product', 'GET', 'admin/products/{{productId}}',
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the full admin product view', function () {",
        "  pm.expect(body).to.include.all.keys('id', 'status', 'version', 'images', 'colors', 'variants');",
        "  pm.expect(body.images).to.be.an('array');",
        "});",
    ),
    examples=[('200 OK', 200, ADMIN_PRODUCT, 'application/json')],
))
UPDATE_PRODUCT_BODY = {
    'name': '{{productName}}', 'slug': '{{productSlug}}', 'categoryId': '{{categoryId}}',
    'shortDescription': 'A test piece from the Postman collection.',
    'description': '{{productDescription}}', 'basePrice': 4900.00, 'currency': 'LKR',
    'isFeatured': True, 'status': 'DRAFT', 'version': '{{productVersion}}',
}
catalogue.append(admin(
    'Admin update product', 'PUT', 'admin/products/{{productId}}',
    body=UPDATE_PRODUCT_BODY,
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('increments the optimistic-lock version and persists changes', function () {",
        "  pm.expect(body.isFeatured).to.eql(true);",
        "  pm.expect(body.version).to.equal(Number(pm.environment.get('productVersion')) + 1);",
        "});",
        "pm.environment.set('productVersion', String(body.version));",
    ),
    examples=[('200 OK', 200, dict(ADMIN_PRODUCT, isFeatured=True, version=1), 'application/json')],
))
catalogue.append(admin(
    'Admin delete throwaway draft', 'DELETE', 'admin/products/{{draftProductId}}',
    tests=js("pm.test('status is 204 No Content', function () {", "  pm.response.to.have.status(204);", "});"),
    examples=[('204 No Content', 204, '', 'text/plain')],
))

# Product colours
catalogue.append(admin(
    'Admin attach color to product', 'POST', 'admin/products/{{productId}}/colors',
    body={'colorId': '{{colorId}}'},
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the attached product colour', function () {",
        "  pm.expect(body.colorId).to.be.a('number');",
        "  pm.expect(body.isActive).to.eql(true);",
        "});",
        "pm.environment.set('productColorId', String(body.productColorId));",
    ),
    examples=[('201 Created', 201, ADMIN_PRODUCT_COLOR, 'application/json')],
))
catalogue.append(admin(
    'Admin update product color', 'PUT', 'admin/products/{{productId}}/colors/{{productColorId}}',
    body={'displayOrder': 2, 'isActive': True},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('persists the display order', function () {",
        "  pm.expect(body.displayOrder).to.eql(2);",
        "});",
    ),
    examples=[('200 OK', 200, dict(ADMIN_PRODUCT_COLOR, displayOrder=2), 'application/json')],
))
# Variants
catalogue.append(admin(
    'Admin create variant with initial stock', 'POST', 'admin/products/{{productId}}/variants',
    body={
        'productColorId': '{{productColorId}}', 'sizeId': '{{sizeId}}',
        'sku': 'PM-{{$timestamp}}', 'priceOverride': 5200.00, 'initialStock': 3,
    },
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('creates the variant, inventory row and optional STOCK_IN', function () {",
        "  pm.expect(body.effectivePrice).to.eql('5200.00');",
        "  pm.expect(body.inventory.quantityOnHand).to.eql(3);",
        "  pm.expect(body.inventory.availableQuantity).to.eql(3);",
        "});",
        "pm.environment.set('variantId', String(body.variantId));",
        "pm.environment.set('variantSku', body.sku);",
        "pm.environment.set('variantVersion', String(body.version));",
    ),
    examples=[('201 Created', 201, ADMIN_VARIANT, 'application/json')],
))
catalogue.append(admin(
    'Admin update variant', 'PUT', 'admin/products/{{productId}}/variants/{{variantId}}',
    body={'priceOverride': 5500.00, 'isActive': True, 'version': '{{variantVersion}}'},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('updates the effective price and bumps the variant version', function () {",
        "  pm.expect(body.effectivePrice).to.eql('5500.00');",
        "  pm.expect(body.version).to.equal(Number(pm.environment.get('variantVersion')) + 1);",
        "});",
        "pm.environment.set('variantVersion', String(body.version));",
    ),
    examples=[('200 OK', 200, dict(ADMIN_VARIANT, priceOverride='5500.00', effectivePrice='5500.00', version=1), 'application/json')],
))
# Images
# Multipart upload request (saved example included).
upload_item = request_item(
    'Admin upload product image', 'POST', 'admin/products/{{productId}}/images',
    admin=True,
    form=[
        OrderedDict([('key', 'file'), ('type', 'file'), ('src', 'docs/postman/fixtures/sample-product.png')]),
        OrderedDict([('key', 'altText'), ('value', 'Postman Dress front'), ('type', 'text')]),
        OrderedDict([('key', 'productColorId'), ('value', '{{productColorId}}'), ('type', 'text')]),
        OrderedDict([('key', 'isPrimary'), ('value', 'true'), ('type', 'text')]),
    ],
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('returns a generated media URL and primary flag', function () {",
        "  pm.expect(body.url).to.include('/api/v1/media/products/');",
        "  pm.expect(body.isPrimary).to.eql(true);",
        "  pm.expect(body).to.include.all.keys('id', 'altText', 'displayOrder', 'productColorId');",
        "});",
        "pm.environment.set('imageId', String(body.id));",
        "pm.environment.set('imageUrl', body.url);",
    ),
    examples=[('201 Created', 201, ADMIN_IMAGE, 'application/json')],
    description='Multipart upload of docs/postman/fixtures/sample-product.png (JPEG, PNG or WebP up to 5 MB; metadata is stripped, key generated by server).',
)
catalogue.append(upload_item)

secondary_upload = request_item(
    'Admin upload secondary image', 'POST', 'admin/products/{{productId}}/images',
    admin=True,
    form=[
        OrderedDict([('key', 'file'), ('type', 'file'), ('src', 'docs/postman/fixtures/sample-product.png')]),
        OrderedDict([('key', 'altText'), ('value', 'Postman Dress side'), ('type', 'text')]),
        OrderedDict([('key', 'productColorId'), ('value', '{{productColorId}}'), ('type', 'text')]),
        OrderedDict([('key', 'isPrimary'), ('value', 'false'), ('type', 'text')]),
    ],
    tests=js(
        "pm.test('status is 201 Created', function () {", "  pm.response.to.have.status(201);", "});",
        "const body = pm.response.json();",
        "pm.test('secondary image is not primary', function () {",
        "  pm.expect(body.isPrimary).to.eql(false);",
        "});",
        "pm.environment.set('secondaryImageId', String(body.id));",
    ),
    examples=[('201 Created', 201, dict(ADMIN_IMAGE, id=2, altText='Postman Dress side', displayOrder=1, isPrimary=False), 'application/json')],
)
catalogue.append(secondary_upload)
catalogue.append(admin(
    'Admin update image metadata', 'PUT', 'admin/products/{{productId}}/images/{{imageId}}',
    body={'altText': 'Postman Dress front updated', 'productColorId': '{{productColorId}}',
          'displayOrder': 0, 'isPrimary': True},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('persists alt text and keeps exactly one primary image', function () {",
        "  pm.expect(body.altText).to.eql('Postman Dress front updated');",
        "  pm.expect(body.isPrimary).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, dict(ADMIN_IMAGE, altText='Postman Dress front updated'), 'application/json')],
))
catalogue.append(admin(
    'Admin delete secondary image', 'DELETE', 'admin/products/{{productId}}/images/{{secondaryImageId}}',
    tests=js("pm.test('status is 204 No Content', function () {", "  pm.response.to.have.status(204);", "});"),
    examples=[('204 No Content', 204, '', 'text/plain')],
))
catalogue.append(admin(
    'Admin publish product', 'PUT', 'admin/products/{{productId}}',
    body=dict(UPDATE_PRODUCT_BODY, status='ACTIVE'),
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('publishes the product once it has an active variant and primary image', function () {",
        "  pm.expect(body.status).to.eql('ACTIVE');",
        "  pm.expect(body.images.some(function (image) { return image.isPrimary; })).to.eql(true);",
        "});",
        "pm.environment.set('productVersion', String(body.version));",
    ),
    examples=[('200 OK', 200, dict(ADMIN_PRODUCT, status='ACTIVE', isFeatured=True, version=2,
                                   images=[ADMIN_IMAGE, dict(ADMIN_IMAGE, id=2, altText='Postman Dress side', displayOrder=1, isPrimary=False)],
                                   colors=[ADMIN_PRODUCT_COLOR], variants=[dict(ADMIN_VARIANT, version=1)]), 'application/json')],
))
catalogue.append(admin(
    'Admin delete variant with stock movements deactivates', 'DELETE', 'admin/products/{{productId}}/variants/{{variantId}}',
    tests=js(
        "pm.test('status is 204 No Content', function () {", "  pm.response.to.have.status(204);", "});",
    ),
    examples=[('204 No Content', 204, '', 'text/plain')],
    description='A variant with stock movements is deactivated rather than deleted.',
))
# Public reads after publish
catalogue.append(pub(
    'Get published product detail', 'GET', 'products/{{productSlug}}',
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('shows every colour and variant price/availability publicly', function () {",
        "  pm.expect(body.slug).to.eql(pm.environment.get('productSlug'));",
        "  pm.expect(body.colors.length).to.be.above(0);",
        "  body.colors[0].sizes.forEach(function (size) {",
        "    pm.expect(size).to.include.all.keys('variantId', 'price', 'inStock', 'availableQuantity', 'lowStock');",
        "  });",
        "});",
    ),
    examples=[('200 OK', 200, PRODUCT_DETAIL_EXAMPLE, 'application/json')],
))
catalogue.append(pub(
    'List products filtered by colour and size', 'GET', 'products',
    query=[('color', '{{colorSlug}}'), ('size', '{{sizeCode}}'), ('sort', 'price_asc'), ('page', '1'), ('pageSize', '12')],
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns matching cards in the page envelope', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.page).to.eql(1);",
        "});",
    ),
    examples=[('200 OK', 200, PRODUCT_LIST_EXAMPLE, 'application/json')],
))
catalogue.append(pub(
    'Get product image media', 'GET', 'media/products/10/abcdef0123456789abcdef0123456789.png',
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "pm.test('returns a cacheable image', function () {",
        "  pm.expect(pm.response.headers.get('Content-Type')).to.match(/^image\\/(png|jpeg|webp)/);",
        "  pm.expect(pm.response.headers.get('Cache-Control')).to.include('immutable');",
        "});",
    ),
    examples=[('200 OK', 200, '<binary PNG image>', 'image/png')],
    description='Use the URL returned by the upload request ({{imageUrl}}) by replacing the path in this saved request.',
))
catalogue.append(admin(
    'Admin remove product color with stock returns 409', 'DELETE', 'admin/products/{{productId}}/colors/{{productColorId}}',
    tests=js(
        "pm.test('status is 409 Conflict', function () {", "  pm.response.to.have.status(409);", "});",
        "const body = pm.response.json();",
        "pm.test('explains the colour is in use', function () {",
        "  pm.expect(body.code).to.eql('RESOURCE_IN_USE');",
        "});",
    ),
    examples=[('409 Conflict', 409, {
        'type': 'https://couzydrezz.example/problems/resource-in-use', 'title': 'Resource in use',
        'status': 409, 'detail': 'The colour has variants with stock movements; deactivate the colour instead.',
        'instance': '/api/v1/admin/products/10/colors/1', 'code': 'RESOURCE_IN_USE',
    }, 'application/problem+json')],
))

# ---- Inventory folder ----
inventory = []
inventory.append(admin(
    'Admin list inventory', 'GET', 'admin/inventory',
    query=[('q', '{{variantSku}}'), ('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns stock rows with derived available quantity and low-stock flag', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.items.length).to.be.above(0);",
        "  const row = body.items[0];",
        "  pm.expect(row).to.include.all.keys('variantId', 'sku', 'quantityOnHand', 'quantityReserved', 'availableQuantity', 'lowStockThreshold', 'lowStock');",
        "  pm.expect(row.availableQuantity).to.eql(row.quantityOnHand - row.quantityReserved);",
        "  pm.expect(row.lowStock).to.eql(row.availableQuantity <= row.lowStockThreshold);",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [INVENTORY_VIEW], 'page': 1, 'pageSize': 20, 'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
inventory.append(admin(
    'Admin list low stock inventory', 'GET', 'admin/inventory',
    query=[('lowStock', 'true'), ('q', '{{variantSku}}')],
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('every returned row is low stock', function () {",
        "  body.items.forEach(function (row) { pm.expect(row.lowStock).to.eql(true); });",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [INVENTORY_VIEW], 'page': 1, 'pageSize': 20, 'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
inventory.append(admin(
    'Admin stock-in adjustment', 'POST', 'admin/inventory/adjustments',
    body={'variantId': '{{variantId}}', 'type': 'STOCK_IN', 'onHandDelta': 2, 'reason': 'Postman restock'},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('increases on-hand stock and keeps reserved unchanged', function () {",
        "  pm.expect(body.quantityOnHand).to.be.at.least(5);",
        "  pm.expect(body.quantityReserved).to.eql(0);",
        "  pm.expect(body.availableQuantity).to.eql(body.quantityOnHand);",
        "});",
        "pm.environment.set('inventoryOnHand', String(body.quantityOnHand));",
    ),
    examples=[('200 OK', 200, INVENTORY_VIEW, 'application/json')],
))
inventory.append(admin(
    'Admin manual adjustment', 'POST', 'admin/inventory/adjustments',
    body={'variantId': '{{variantId}}', 'type': 'ADJUSTMENT', 'onHandDelta': -1, 'reason': 'Postman stock count correction'},
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('decreases on-hand stock after a reasoned adjustment', function () {",
        "  pm.expect(body.quantityOnHand).to.be.at.least(4);",
        "  pm.expect(body.availableQuantity).to.eql(body.quantityOnHand - body.quantityReserved);",
        "});",
    ),
    examples=[('200 OK', 200, dict(INVENTORY_VIEW, quantityOnHand=4, availableQuantity=4), 'application/json')],
))
inventory.append(admin(
    'Admin invalid adjustment returns 400', 'POST', 'admin/inventory/adjustments',
    body={'variantId': '{{variantId}}', 'type': 'ADJUSTMENT', 'onHandDelta': 1, 'reason': '   '},
    tests=js(
        "pm.test('status is 400 Bad Request', function () {", "  pm.response.to.have.status(400);", "});",
        "const body = pm.response.json();",
        "pm.test('validation problem includes the reason field error', function () {",
        "  pm.expect(body.code).to.eql('VALIDATION_FAILED');",
        "  pm.expect(body.fieldErrors).to.be.an('array');",
        "});",
    ),
    examples=[('400 Bad Request', 400, {
        'type': 'https://couzydrezz.example/problems/validation-failed', 'title': 'Validation failed',
        'status': 400, 'detail': 'One or more fields are invalid.',
        'instance': '/api/v1/admin/inventory/adjustments', 'code': 'VALIDATION_FAILED',
        'fieldErrors': [{'field': 'reason', 'message': 'ADJUSTMENT requires a reason.'}],
    }, 'application/problem+json')],
))
inventory.append(admin(
    'Admin list inventory movements', 'GET', 'admin/inventory/{{variantId}}/movements',
    query=[('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () {", "  pm.response.to.have.status(200);", "});",
        "const body = pm.response.json();",
        "pm.test('returns the append-only ledger newest first', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.items.length).to.be.at.least(3);",
        "  const first = body.items[0];",
        "  pm.expect(first).to.include.all.keys('id', 'variantId', 'type', 'onHandDelta', 'reservedDelta');",
        "  pm.expect(first.type).to.eql('ADJUSTMENT');",
        "});",
    ),
    examples=[('200 OK', 200, {
        'items': [
            dict(MOVEMENT, id=3, type='ADJUSTMENT', onHandDelta=-1, reason='Postman stock count correction'),
            MOVEMENT,
            dict(MOVEMENT, id=1, onHandDelta=3, reason='Initial stock', createdAt='2026-12-25T05:04:00Z'),
        ], 'page': 1, 'pageSize': 20, 'totalItems': 3, 'totalPages': 1,
    }, 'application/json')],
))

# ---- Phase 3: addresses, cart, checkout and orders, admin orders, webhooks ----
CUSTOMER_TOKEN = {'key': 'Authorization', 'value': 'Bearer {{accessToken}}'}


def p3_item(name, method, path, query=None, body=None, headers=None, tests=None, examples=None,
            description=None, urlencoded=None, prerequest=None, public=False):
    request = OrderedDict()
    request['method'] = method
    if description:
        request['description'] = description
    hdrs = []
    if not public:
        hdrs.append(CUSTOMER_TOKEN)
    if body is not None:
        hdrs.append(JSON_HEADER)
    if urlencoded is not None:
        hdrs.append({'key': 'Content-Type', 'value': 'application/x-www-form-urlencoded'})
    if headers:
        hdrs.extend(headers)
    request['header'] = hdrs
    request['url'] = url(path, query)
    if body is not None:
        request['body'] = OrderedDict([('mode', 'raw'), ('raw', json.dumps(body, indent=2))])
    if urlencoded is not None:
        request['body'] = OrderedDict([
            ('mode', 'urlencoded'),
            ('urlencoded', [OrderedDict([('key', k), ('value', v), ('type', 'text')]) for k, v in urlencoded]),
        ])
    events = []
    if prerequest:
        events.append(OrderedDict([
            ('listen', 'prerequest'),
            ('script', OrderedDict([('type', 'text/javascript'), ('exec', prerequest)])),
        ]))
    events.append(OrderedDict([
        ('listen', 'test'),
        ('script', OrderedDict([('type', 'text/javascript'), ('exec', tests or [])])),
    ]))
    item = OrderedDict([('name', name), ('event', events), ('request', request)])
    responses = []
    for ex_name, code, ex_body, ex_ct in (examples or []):
        ex = example(ex_name, code, ex_body, ex_ct)
        ex['originalRequest'] = json.loads(json.dumps(request))
        responses.append(ex)
    item['response'] = responses
    return item


def problem(code, detail, field_errors=None, instance='/api/v1'):
    http_status = {
        'VALIDATION_FAILED': 400, 'INVALID_SIGNATURE': 400,
        'RESOURCE_NOT_FOUND': 404,
        'INSUFFICIENT_STOCK': 409, 'IDEMPOTENCY_KEY_REUSED': 409,
        'INVALID_STATE_TRANSITION': 409, 'ORDER_NOT_PAYABLE': 409,
        'PARTIAL_REFUND_UNSUPPORTED': 422,
        'PAYMENT_PROVIDER_ERROR': 502,
    }.get(code, 400)
    body = {
        'type': 'https://couzydrezz.example/problems/' + code.lower().replace('_', '-'),
        'title': code.replace('_', ' ').title(),
        'status': http_status,
        'detail': detail,
        'instance': instance,
        'code': code,
    }
    if field_errors:
        body['fieldErrors'] = field_errors
    return body


ADDRESS_HOME = {
    'id': 101, 'label': 'Home', 'recipientName': 'Nimali Perera', 'phone': '+94771234567',
    'line1': '12 Temple Road', 'line2': None, 'province': 'Western', 'district': 'Colombo',
    'city': 'Colombo', 'postalCode': '00100', 'countryCode': 'LK',
    'isDefaultShipping': True, 'isDefaultBilling': True,
    'createdAt': '2026-12-28T05:00:00Z', 'updatedAt': '2026-12-28T05:00:00Z',
}
ADDRESS_WORK = dict(ADDRESS_HOME, id=102, label='Work', line1='45 Galle Road', city='Dehiwala',
                    postalCode='10350', isDefaultShipping=False, isDefaultBilling=False)
CART_ITEM = {
    'variantId': 1, 'productId': 10, 'productName': 'Postman Dress', 'productSlug': 'postman-dress',
    'variantSku': 'CD-PM-10', 'colorName': 'Blush', 'sizeLabel': 'M', 'imageUrl': None,
    'unitPrice': '4500.00', 'quantity': 1, 'lineTotal': '4500.00',
    'availability': 'OK', 'availableQuantity': 4,
}
CART_ONE = {'items': [CART_ITEM], 'subtotal': '4500.00', 'currency': 'LKR', 'totalQuantity': 1}
CART_TWO = dict(CART_ONE, items=[dict(CART_ITEM, quantity=2, lineTotal='9000.00')],
                subtotal='9000.00', totalQuantity=2)
PREVIEW_TWO = {
    'items': [dict(CART_ITEM, quantity=2, lineTotal='9000.00')],
    'subtotal': '9000.00', 'shippingFee': '350.00', 'taxTotal': '0.00', 'discountTotal': '0.00',
    'grandTotal': '9350.00', 'currency': 'LKR', 'warnings': [],
}
PREVIEW_ONE = dict(PREVIEW_TWO, subtotal='4500.00', grandTotal='4850.00',
                   items=[CART_ITEM])
PAYMENT_COD = {
    'id': 501, 'provider': 'COD', 'providerReference': 'COD-501', 'status': 'PENDING',
    'amount': '9350.00', 'currency': 'LKR', 'methodDetail': 'CASH_ON_DELIVERY',
    'redirectUrl': None, 'failureCode': None, 'failureMessage': None, 'paidAt': None,
    'refundedAt': None, 'createdAt': '2026-12-28T05:10:00Z', 'updatedAt': '2026-12-28T05:10:00Z',
}
PAYMENT_ONLINE_PENDING = dict(PAYMENT_COD, id=502, provider='FAKE',
                              providerReference='FAKE-7A1C2E3D4F5061728394A5B6C7D8E9F0',
                              amount='4850.00', methodDetail='ONLINE',
                              redirectUrl='http://localhost:5173/fake-gateway?order=CD-20261228-7KQ2M9XA&payment=FAKE-7A1C2E3D4F5061728394A5B6C7D8E9F0')
PAYMENT_ONLINE_PAID = dict(PAYMENT_ONLINE_PENDING, status='PAID', paidAt='2026-12-28T05:15:00Z',
                           updatedAt='2026-12-28T05:15:00Z')
COD_ORDER = {
    'orderNumber': 'CD-20261228-COD12345', 'status': 'PROCESSING', 'paymentMethod': 'COD',
    'currency': 'LKR', 'subtotal': '9000.00', 'shippingFee': '350.00', 'taxTotal': '0.00',
    'discountTotal': '0.00', 'grandTotal': '9350.00', 'placedAt': '2026-12-28T05:10:00Z',
    'confirmedAt': '2026-12-28T05:10:00Z', 'shippedAt': None, 'deliveredAt': None,
    'cancelledAt': None, 'cancellationReason': None, 'stockReservedUntil': None,
    'carrier': None, 'trackingNumber': None, 'trackingUrl': None,
    'shippingAddress': {k: ADDRESS_HOME[k] for k in ('recipientName', 'phone', 'line1', 'line2',
                                                     'province', 'district', 'city', 'postalCode', 'countryCode')},
    'billingAddress': None,
    'items': [{'id': 701, 'variantId': 1, 'productName': 'Postman Dress', 'productSlug': 'postman-dress',
               'variantSku': 'CD-PM-10', 'colorName': 'Blush', 'sizeLabel': 'M', 'imageUrl': None,
               'unitPrice': '4500.00', 'quantity': 2, 'lineTotal': '9000.00', 'reviewEligible': False}],
    'statusHistory': [
        {'fromStatus': None, 'toStatus': 'PROCESSING', 'changedByUserId': 5,
         'note': 'Cash on delivery order placed.', 'createdAt': '2026-12-28T05:10:00Z'},
    ],
    'payment': PAYMENT_COD,
}
ONLINE_ORDER = dict(
    COD_ORDER, orderNumber='CD-20261228-ONL12345', status='AWAITING_PAYMENT', paymentMethod='ONLINE',
    subtotal='4500.00', grandTotal='4850.00', confirmedAt=None, stockReservedUntil='2026-12-28T05:40:00Z',
    items=[COD_ORDER['items'][0] | {'quantity': 1, 'lineTotal': '4500.00'}],
    statusHistory=[{'fromStatus': None, 'toStatus': 'AWAITING_PAYMENT', 'changedByUserId': 5,
                    'note': 'Online payment initiated.', 'createdAt': '2026-12-28T05:12:00Z'}],
    payment=PAYMENT_ONLINE_PENDING,
)
ONLINE_ORDER_PAID = dict(
    ONLINE_ORDER, status='PROCESSING', confirmedAt='2026-12-28T05:15:00Z', payment=PAYMENT_ONLINE_PAID,
    statusHistory=ONLINE_ORDER['statusHistory'] + [
        {'fromStatus': 'AWAITING_PAYMENT', 'toStatus': 'PROCESSING', 'changedByUserId': None,
         'note': 'Payment confirmed by gateway notification.', 'createdAt': '2026-12-28T05:15:00Z'},
    ],
)


def fresh_key_script(prefix, var_name):
    return js(
        "pm.environment.set('%s', '%s-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8));" % (var_name, prefix),
        "pm.environment.set('idempotencyKey', pm.environment.get('%s'));" % var_name,
    )


addresses = []
addresses.append(p3_item(
    'List addresses', 'GET', 'account/addresses',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns an array of addresses', function () { pm.expect(body).to.be.an('array'); });",
    ),
    examples=[('200 OK', 200, [ADDRESS_HOME, ADDRESS_WORK], 'application/json')],
))
addresses.append(p3_item(
    'Create shipping address (Home)', 'POST', 'account/addresses',
    body={'label': 'Home', 'recipientName': 'Nimali Perera', 'phone': '0771234567',
          'line1': '12 Temple Road', 'line2': None, 'province': 'Western', 'district': 'Colombo',
          'city': 'Colombo', 'postalCode': '00100', 'countryCode': 'LK',
          'isDefaultShipping': True, 'isDefaultBilling': True},
    tests=js(
        "pm.test('status is 201 Created', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('normalises the phone to E.164 and defaults country to LK', function () {",
        "  pm.expect(body.phone).to.eql('+94771234567');",
        "  pm.expect(body.countryCode).to.eql('LK');",
        "  pm.expect(body.isDefaultShipping).to.eql(true);",
        "  pm.expect(body.isDefaultBilling).to.eql(true);",
        "});",
        "pm.environment.set('addressId', String(body.id));",
    ),
    examples=[('201 Created', 201, ADDRESS_HOME, 'application/json')],
))
addresses.append(p3_item(
    'Create second address (Work)', 'POST', 'account/addresses',
    body={'label': 'Work', 'recipientName': 'Nimali Perera', 'phone': '+94771234567',
          'line1': '45 Galle Road', 'line2': 'Floor 2', 'province': 'Western', 'district': 'Colombo',
          'city': 'Dehiwala', 'postalCode': '10350', 'countryCode': 'LK',
          'isDefaultShipping': False, 'isDefaultBilling': False},
    tests=js(
        "pm.test('status is 201 Created', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('second address is not a default', function () {",
        "  pm.expect(body.isDefaultShipping).to.eql(false);",
        "  pm.expect(body.isDefaultBilling).to.eql(false);",
        "});",
        "pm.environment.set('secondAddressId', String(body.id));",
    ),
    examples=[('201 Created', 201, ADDRESS_WORK, 'application/json')],
))
addresses.append(p3_item(
    'Get one address', 'GET', 'account/addresses/{{addressId}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns the requested address', function () { pm.expect(String(body.id)).to.eql(pm.environment.get('addressId')); });",
    ),
    examples=[('200 OK', 200, ADDRESS_HOME, 'application/json')],
))
addresses.append(p3_item(
    'Update second address', 'PUT', 'account/addresses/{{secondAddressId}}',
    body={'label': 'Work', 'recipientName': 'Nimali Perera', 'phone': '+94771234567',
          'line1': '45 Galle Road', 'line2': 'Floor 2', 'province': 'Central', 'district': 'Kandy',
          'city': 'Kandy', 'postalCode': '20000', 'countryCode': 'LK',
          'isDefaultShipping': False, 'isDefaultBilling': False},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('updates city and province', function () {",
        "  pm.expect(body.city).to.eql('Kandy');",
        "  pm.expect(body.district).to.eql('Kandy');",
        "});",
    ),
    examples=[('200 OK', 200, dict(ADDRESS_WORK, province='Central', district='Kandy', city='Kandy', postalCode='20000'), 'application/json')],
))
addresses.append(p3_item(
    'Set default shipping to Work', 'POST', 'account/addresses/{{secondAddressId}}/set-default',
    body={'type': 'SHIPPING'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('second address becomes default shipping only', function () {",
        "  pm.expect(body.isDefaultShipping).to.eql(true);",
        "  pm.expect(body.isDefaultBilling).to.eql(false);",
        "});",
    ),
    examples=[('200 OK', 200, dict(ADDRESS_WORK, province='Central', district='Kandy', city='Kandy', postalCode='20000', isDefaultShipping=True), 'application/json')],
))
addresses.append(p3_item(
    'Restore default shipping to Home', 'POST', 'account/addresses/{{addressId}}/set-default',
    body={'type': 'SHIPPING'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('home is default shipping again', function () { pm.expect(body.isDefaultShipping).to.eql(true); });",
    ),
    examples=[('200 OK', 200, ADDRESS_HOME, 'application/json')],
))
addresses.append(p3_item(
    'Invalid phone returns 400', 'POST', 'account/addresses',
    body={'recipientName': 'Nimali Perera', 'phone': '12345', 'line1': '12 Temple Road',
          'province': 'Western', 'district': 'Colombo', 'city': 'Colombo', 'postalCode': '00100'},
    tests=js(
        "pm.test('status is 400 Bad Request', function () { pm.response.to.have.status(400); });",
        "const body = pm.response.json();",
        "pm.test('reports VALIDATION_FAILED with the phone field', function () {",
        "  pm.expect(body.code).to.eql('VALIDATION_FAILED');",
        "  pm.expect(body.fieldErrors.some(function (f) { return f.field === 'phone'; })).to.eql(true);",
        "});",
    ),
    examples=[('400 Bad Request', 400, dict(
        problem('VALIDATION_FAILED', 'One or more fields are invalid.',
                [{'field': 'phone', 'message': 'Phone must be in 07XXXXXXXX or +947XXXXXXXX form.'}], '/api/v1/account/addresses')), 'application/problem+json')],
))
addresses.append(p3_item(
    'Delete second address', 'DELETE', 'account/addresses/{{secondAddressId}}',
    tests=js(
        "pm.test('status is 204 No Content', function () { pm.response.to.have.status(204); });",
    ),
    examples=[('204 No Content', 204, '', 'text/plain')],
))
# Delete has no response body; provide an empty example body cleanly.
addresses[-1]['response'][0]['body'] = ''

cart = []
cart.append(p3_item(
    'View cart', 'GET', 'cart',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns server-recalculated cart shape', function () {",
        "  pm.expect(body).to.include.all.keys('items', 'subtotal', 'currency', 'totalQuantity');",
        "  pm.expect(body.items).to.be.an('array');",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [], 'subtotal': '0.00', 'currency': 'LKR', 'totalQuantity': 0}, 'application/json')],
))
cart.append(p3_item(
    'Add variant to bag', 'POST', 'cart/items',
    body={'variantId': '{{variantId}}', 'quantity': 1},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns one line with server price and availability', function () {",
        "  pm.expect(body.items).to.be.an('array').and.have.length(1);",
        "  pm.expect(body.items[0]).to.include.all.keys('variantId', 'unitPrice', 'lineTotal', 'availability', 'availableQuantity');",
        "  pm.expect(body.totalQuantity).to.eql(body.items[0].quantity);",
        "});",
    ),
    examples=[('200 OK', 200, CART_ONE, 'application/json')],
))
cart.append(p3_item(
    'Update bag line quantity to 2', 'PATCH', 'cart/items/{{variantId}}',
    body={'quantity': 2},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('recalculates the line total from server price', function () {",
        "  const line = body.items[0];",
        "  pm.expect(line.quantity).to.eql(2);",
        "  pm.expect(Number(line.lineTotal)).to.eql(Number(line.unitPrice) * 2);",
        "  pm.expect(Number(body.subtotal)).to.eql(Number(line.lineTotal));",
        "});",
    ),
    examples=[('200 OK', 200, CART_TWO, 'application/json')],
))
cart.append(p3_item(
    'Add beyond available stock returns 409', 'POST', 'cart/items',
    body={'variantId': '{{variantId}}', 'quantity': 99},
    tests=js(
        "pm.test('status is 409 Conflict', function () { pm.response.to.have.status(409); });",
        "const body = pm.response.json();",
        "pm.test('returns INSUFFICIENT_STOCK naming the available quantity', function () {",
        "  pm.expect(body.code).to.eql('INSUFFICIENT_STOCK');",
        "  pm.expect(body.detail).to.include('available');",
        "});",
    ),
    examples=[('409 Conflict', 409, dict(
        problem('INSUFFICIENT_STOCK', 'Only 4 units of Postman Dress are available.',
                [{'field': 'quantity', 'message': 'Must be between 1 and 4.'}], '/api/v1/cart/items')), 'application/problem+json')],
))
cart.append(p3_item(
    'Remove bag line', 'DELETE', 'cart/items/{{variantId}}',
    tests=js(
        "pm.test('status is 204 No Content', function () { pm.response.to.have.status(204); });",
    ),
    examples=[('204 No Content', 204, '', 'text/plain')],
))
cart[-1]['response'][0]['body'] = ''
cart.append(p3_item(
    'Clear bag', 'DELETE', 'cart',
    tests=js(
        "pm.test('status is 204 No Content', function () { pm.response.to.have.status(204); });",
    ),
    examples=[('204 No Content', 204, '', 'text/plain')],
))
cart[-1]['response'][0]['body'] = ''

checkout = []
checkout.append(p3_item(
    'Get public payment configuration', 'GET', 'payments/config',
    public=True,
    description='Public capability flag used by the storefront to hide /fake-gateway unless the active adapter is the local fake. No secrets are exposed.',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('reports the fake gateway capability flag', function () {",
        "  pm.expect(body.fakeGatewayEnabled).to.be.a('boolean');",
        "});",
    ),
    examples=[('200 OK', 200, {'fakeGatewayEnabled': True}, 'application/json')],
))
checkout.append(p3_item(
    'Add item for COD checkout', 'POST', 'cart/items',
    body={'variantId': '{{variantId}}', 'quantity': 2},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "pm.test('bag has two units', function () { pm.expect(pm.response.json().totalQuantity).to.eql(2); });",
    ),
    examples=[('200 OK', 200, CART_TWO, 'application/json')],
))
checkout.append(p3_item(
    'Preview checkout totals', 'POST', 'checkout/preview',
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': None},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('applies flat shipping and zero tax with consistent totals', function () {",
        "  pm.expect(body.currency).to.eql('LKR');",
        "  pm.expect(Number(body.shippingFee)).to.eql(350);",
        "  pm.expect(Number(body.taxTotal)).to.eql(0);",
        "  pm.expect(Number(body.grandTotal)).to.eql(Number(body.subtotal) + Number(body.shippingFee) + Number(body.taxTotal) - Number(body.discountTotal));",
        "  pm.expect(body.warnings).to.be.an('array');",
        "});",
        "pm.environment.set('previewGrandTotal', body.grandTotal);",
        "pm.environment.set('previewSubtotal', body.subtotal);",
    ),
    examples=[('200 OK', 200, PREVIEW_TWO, 'application/json')],
))
checkout.append(p3_item(
    'Place COD order', 'POST', 'account/orders',
    headers=[{'key': 'Idempotency-Key', 'value': '{{idempotencyKey}}'}],
    prerequest=fresh_key_script('COD', 'codOrderKey'),
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': None, 'paymentMethod': 'COD'},
    tests=js(
        "pm.test('status is 201 Created', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('COD order is PROCESSING with matching server totals', function () {",
        "  pm.expect(body.orderNumber).to.match(/^CD-\\d{8}-[A-Z0-9]{8}$/);",
        "  pm.expect(body.status).to.eql('PROCESSING');",
        "  pm.expect(body.paymentMethod).to.eql('COD');",
        "  pm.expect(body.grandTotal).to.eql(pm.environment.get('previewGrandTotal'));",
        "  pm.expect(body.payment.provider).to.eql('COD');",
        "  pm.expect(body.statusHistory.length).to.be.at.least(1);",
        "});",
        "pm.environment.set('codOrderNumber', body.orderNumber);",
    ),
    examples=[('201 Created', 201, COD_ORDER, 'application/json')],
))
checkout.append(p3_item(
    'Replay COD order with same key and body', 'POST', 'account/orders',
    headers=[{'key': 'Idempotency-Key', 'value': '{{codOrderKey}}'}],
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': None, 'paymentMethod': 'COD'},
    tests=js(
        "pm.test('status is 201 Created (original result replayed)', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('returns the original order without creating another', function () {",
        "  pm.expect(body.orderNumber).to.eql(pm.environment.get('codOrderNumber'));",
        "});",
    ),
    examples=[('201 Created (replay)', 201, COD_ORDER, 'application/json')],
))
checkout.append(p3_item(
    'Reuse Idempotency-Key with different payload returns 409', 'POST', 'account/orders',
    headers=[{'key': 'Idempotency-Key', 'value': '{{codOrderKey}}'}],
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': '{{addressId}}', 'paymentMethod': 'COD'},
    tests=js(
        "pm.test('status is 409 Conflict', function () { pm.response.to.have.status(409); });",
        "pm.test('returns IDEMPOTENCY_KEY_REUSED', function () { pm.expect(pm.response.json().code).to.eql('IDEMPOTENCY_KEY_REUSED'); });",
    ),
    examples=[('409 Conflict', 409, dict(
        problem('IDEMPOTENCY_KEY_REUSED', 'This Idempotency-Key was already used with a different request payload.', None, '/api/v1/account/orders')), 'application/problem+json')],
))
checkout.append(p3_item(
    'List my orders', 'GET', 'account/orders', query=[('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('paged history contains the placed COD order', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.items.some(function (o) { return o.orderNumber === pm.environment.get('codOrderNumber'); })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [dict({
        'orderNumber': COD_ORDER['orderNumber'], 'status': 'PROCESSING', 'paymentMethod': 'COD',
        'currency': 'LKR', 'grandTotal': '9350.00', 'totalQuantity': 2,
        'placedAt': COD_ORDER['placedAt'], 'stockReservedUntil': None, 'paymentStatus': 'PENDING',
    })], 'page': 1, 'pageSize': 20, 'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
checkout.append(p3_item(
    'Get COD order detail', 'GET', 'account/orders/{{codOrderNumber}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('detail includes snapshot items, address and timeline', function () {",
        "  pm.expect(body.orderNumber).to.eql(pm.environment.get('codOrderNumber'));",
        "  pm.expect(body.items.length).to.be.at.least(1);",
        "  pm.expect(body.shippingAddress.city).to.be.a('string');",
        "  pm.expect(body.statusHistory[0].toStatus).to.eql('PROCESSING');",
        "});",
    ),
    examples=[('200 OK', 200, COD_ORDER, 'application/json')],
))
checkout.append(p3_item(
    'Cancel COD order before shipment', 'POST', 'account/orders/{{codOrderNumber}}/cancel',
    body={'reason': 'Changed my mind before dispatch'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('order is CANCELLED and history records the transition', function () {",
        "  pm.expect(body.status).to.eql('CANCELLED');",
        "  pm.expect(body.cancelledAt).to.not.be.null;",
        "  const last = body.statusHistory[body.statusHistory.length - 1];",
        "  pm.expect(last.fromStatus).to.eql('PROCESSING');",
        "  pm.expect(last.toStatus).to.eql('CANCELLED');",
        "});",
    ),
    examples=[('200 OK', 200, dict(
        COD_ORDER, status='CANCELLED', cancelledAt='2026-12-28T05:11:00Z',
        cancellationReason='Changed my mind before dispatch',
        statusHistory=COD_ORDER['statusHistory'] + [
            {'fromStatus': 'PROCESSING', 'toStatus': 'CANCELLED', 'changedByUserId': 5,
             'note': 'Changed my mind before dispatch', 'createdAt': '2026-12-28T05:11:00Z'},
        ]), 'application/json')],
))
checkout.append(p3_item(
    'Cancel already cancelled order returns 409', 'POST', 'account/orders/{{codOrderNumber}}/cancel',
    body={'reason': 'Again'},
    tests=js(
        "pm.test('status is 409 Conflict', function () { pm.response.to.have.status(409); });",
        "pm.test('returns INVALID_STATE_TRANSITION', function () { pm.expect(pm.response.json().code).to.eql('INVALID_STATE_TRANSITION'); });",
    ),
    examples=[('409 Conflict', 409, dict(
        problem('INVALID_STATE_TRANSITION', 'Order cannot move from CANCELLED to CANCELLED.', None,
                '/api/v1/account/orders/CD-20261228-COD12345/cancel')), 'application/problem+json')],
))
checkout.append(p3_item(
    'Add item for online checkout', 'POST', 'cart/items',
    body={'variantId': '{{variantId}}', 'quantity': 1},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "pm.test('bag has one unit', function () { pm.expect(pm.response.json().totalQuantity).to.eql(1); });",
    ),
    examples=[('200 OK', 200, CART_ONE, 'application/json')],
))
checkout.append(p3_item(
    'Preview online checkout totals', 'POST', 'checkout/preview',
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': None},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('grand total equals subtotal plus flat shipping', function () {",
        "  pm.expect(Number(body.grandTotal)).to.eql(Number(body.subtotal) + Number(body.shippingFee));",
        "});",
        "pm.environment.set('previewGrandTotal', body.grandTotal);",
    ),
    examples=[('200 OK', 200, PREVIEW_ONE, 'application/json')],
))
checkout.append(p3_item(
    'Place ONLINE order', 'POST', 'account/orders',
    headers=[{'key': 'Idempotency-Key', 'value': '{{idempotencyKey}}'}],
    prerequest=fresh_key_script('ONL', 'onlineOrderKey'),
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': None, 'paymentMethod': 'ONLINE'},
    tests=js(
        "pm.test('status is 201 Created', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('online order awaits payment with a fake-gateway redirect and stock hold', function () {",
        "  pm.expect(body.status).to.eql('AWAITING_PAYMENT');",
        "  pm.expect(body.paymentMethod).to.eql('ONLINE');",
        "  pm.expect(body.stockReservedUntil).to.not.be.null;",
        "  pm.expect(body.payment.status).to.eql('PENDING');",
        "  pm.expect(body.payment.redirectUrl).to.include('/fake-gateway?order=');",
        "});",
        "pm.environment.set('onlineOrderNumber', body.orderNumber);",
        "pm.environment.set('paymentReference', body.payment.providerReference);",
        "pm.environment.set('onlineRedirectUrl', body.payment.redirectUrl);",
    ),
    examples=[('201 Created', 201, ONLINE_ORDER, 'application/json')],
))
checkout.append(p3_item(
    'Retry online payment while hold is active', 'POST', 'account/orders/{{onlineOrderNumber}}/payments',
    headers=[{'key': 'Idempotency-Key', 'value': '{{idempotencyKey}}'}],
    prerequest=fresh_key_script('RETRY', 'onlineRetryKey'),
    tests=js(
        "pm.test('status is 201 Created', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('creates a fresh pending attempt with a redirect', function () {",
        "  pm.expect(body.orderNumber).to.eql(pm.environment.get('onlineOrderNumber'));",
        "  pm.expect(body.payment.status).to.eql('PENDING');",
        "  pm.expect(body.payment.redirectUrl).to.include('/fake-gateway?order=');",
        "  pm.expect(body.stockReservedUntil).to.be.a('string');",
        "});",
        "pm.environment.set('paymentReference', body.payment.providerReference);",
        "pm.environment.set('onlineRedirectUrl', body.payment.redirectUrl);",
    ),
    examples=[('201 Created', 201, {
        'orderNumber': ONLINE_ORDER['orderNumber'],
        'stockReservedUntil': ONLINE_ORDER['stockReservedUntil'],
        'payment': PAYMENT_ONLINE_PENDING,
    }, 'application/json')],
))
checkout.append(p3_item(
    'Fake gateway simulate SUCCESS', 'POST', 'fake-gateway/checkout/{{paymentReference}}/simulate',
    body={'outcome': 'SUCCESS'},
    description='Local/test fake adapter only. Builds a signed PayHere-shaped form notification and runs it through POST /api/v1/webhooks/payments/fake.',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('signed notification moves the order to PROCESSING', function () {",
        "  pm.expect(body.orderNumber).to.eql(pm.environment.get('onlineOrderNumber'));",
        "  pm.expect(body.outcome).to.eql('SUCCESS');",
        "  pm.expect(body.orderStatus).to.eql('PROCESSING');",
        "});",
    ),
    examples=[('200 OK', 200, {'orderNumber': ONLINE_ORDER['orderNumber'], 'outcome': 'SUCCESS', 'orderStatus': 'PROCESSING'}, 'application/json')],
))
checkout.append(p3_item(
    'Get paid online order', 'GET', 'account/orders/{{onlineOrderNumber}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('is PROCESSING with a PAID payment and full timeline', function () {",
        "  pm.expect(body.status).to.eql('PROCESSING');",
        "  pm.expect(body.payment.status).to.eql('PAID');",
        "  pm.expect(body.payment.paidAt).to.not.be.null;",
        "  const transitions = body.statusHistory.map(function (h) { return h.toStatus; });",
        "  pm.expect(transitions).to.include('AWAITING_PAYMENT');",
        "  pm.expect(transitions).to.include('PROCESSING');",
        "});",
    ),
    examples=[('200 OK', 200, ONLINE_ORDER_PAID, 'application/json')],
))

admin_orders = []
admin_orders.append(admin(
    'Admin default order queue (PROCESSING, oldest first)', 'GET', 'admin/orders',
    query=[('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns the PROCESSING queue page', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.items.every(function (o) { return o.status === 'PROCESSING'; })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, {
        'items': [{'orderNumber': ONLINE_ORDER['orderNumber'], 'status': 'PROCESSING', 'paymentMethod': 'ONLINE',
                   'currency': 'LKR', 'grandTotal': '4850.00', 'totalQuantity': 1,
                   'placedAt': '2026-12-28T05:12:00Z', 'stockReservedUntil': '2026-12-28T05:40:00Z',
                   'userId': 5, 'customerEmail': 'customer@example.com', 'customerName': 'Nimali Perera'}],
        'page': 1, 'pageSize': 20, 'totalItems': 1, 'totalPages': 1,
    }, 'application/json')],
    description='Requires an ADMIN access token from Authentication > Login. Phase 4A adds shipment, delivery and admin cancellation in the Admin Fulfilment folder.',
))
admin_orders.append(admin(
    'Admin filtered queue', 'GET', 'admin/orders',
    query=[('status', 'ALL'), ('paymentMethod', 'ONLINE'), ('sort', 'newest'), ('q', '{{onlineOrderNumber}}'), ('page', '1'), ('pageSize', '10')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('filter returns the online order', function () {",
        "  pm.expect(body.items.some(function (o) { return o.orderNumber === pm.environment.get('onlineOrderNumber'); })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, {
        'items': [{'orderNumber': ONLINE_ORDER['orderNumber'], 'status': 'PROCESSING', 'paymentMethod': 'ONLINE',
                   'currency': 'LKR', 'grandTotal': '4850.00', 'totalQuantity': 1,
                   'placedAt': '2026-12-28T05:12:00Z', 'stockReservedUntil': '2026-12-28T05:40:00Z',
                   'userId': 5, 'customerEmail': 'customer@example.com', 'customerName': 'Nimali Perera'}],
        'page': 1, 'pageSize': 10, 'totalItems': 1, 'totalPages': 1,
    }, 'application/json')],
))
admin_orders.append(admin(
    'Admin order detail', 'GET', 'admin/orders/{{onlineOrderNumber}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('detail includes customer, payments, history and stock movements', function () {",
        "  pm.expect(body.customer.email).to.be.a('string').and.not.empty;",
        "  pm.expect(body.payments.length).to.be.at.least(1);",
        "  pm.expect(body.statusHistory.length).to.be.at.least(2);",
        "  pm.expect(body.stockMovements.some(function (m) { return m.type === 'RESERVATION'; })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, dict(ONLINE_ORDER_PAID, customer={
        'userId': 5, 'email': 'customer@example.com', 'firstName': 'Nimali', 'lastName': 'Perera',
        'phone': '+94771234567'}, payments=[dict(PAYMENT_ONLINE_PENDING, status='CANCELLED'), PAYMENT_ONLINE_PAID],
        stockMovements=[{'id': 901, 'variantId': 1, 'type': 'RESERVATION', 'onHandDelta': 0,
                         'reservedDelta': 1, 'reason': 'Order CD-20261228-ONL12345',
                         'actorUserId': 5, 'createdAt': '2026-12-28T05:12:00Z'}]), 'application/json')],
))
admin_orders.append(admin(
    'Admin unknown order returns 404', 'GET', 'admin/orders/CD-19990101-NOTFOUND',
    tests=js(
        "pm.test('status is 404 Not Found', function () { pm.response.to.have.status(404); });",
        "pm.test('returns RESOURCE_NOT_FOUND', function () { pm.expect(pm.response.json().code).to.eql('RESOURCE_NOT_FOUND'); });",
    ),
    examples=[('404 Not Found', 404, problem('RESOURCE_NOT_FOUND', 'The order does not exist.', None,
                                             '/api/v1/admin/orders/CD-19990101-NOTFOUND'), 'application/problem+json')],
))
admin_orders.append(admin(
    'Admin invalid status filter returns 400', 'GET', 'admin/orders', query=[('status', 'BOGUS')],
    tests=js(
        "pm.test('status is 400 Bad Request', function () { pm.response.to.have.status(400); });",
        "pm.test('returns VALIDATION_FAILED', function () { pm.expect(pm.response.json().code).to.eql('VALIDATION_FAILED'); });",
    ),
    examples=[('400 Bad Request', 400, dict(
        problem('VALIDATION_FAILED', 'One or more fields are invalid.',
                [{'field': 'status', 'message': 'Status filter is invalid.'}], '/api/v1/admin/orders')), 'application/problem+json')],
))

# ---- Phase 4A: admin fulfilment, payments and refunds ----
ADMIN_ORDER_SNAPSHOT = {
    'orderId': 801, 'orderNumber': ONLINE_ORDER['orderNumber'], 'userId': 5,
    'status': 'CANCELLED', 'paymentMethod': 'ONLINE', 'currency': 'LKR', 'grandTotal': '4850.00',
    'placedAt': '2026-12-28T05:12:00Z', 'confirmedAt': '2026-12-28T05:15:00Z',
    'shippedAt': None, 'deliveredAt': None, 'cancelledAt': '2026-12-28T05:20:00Z',
    'cancellationReason': 'Customer requested cancellation',
    'customerEmail': 'customer@example.com', 'customerName': 'Nimali Perera',
}
REFUND_FAILED = {
    'id': 801, 'paymentId': 502, 'orderId': 801, 'amount': '4850.00', 'currency': 'LKR',
    'mode': 'API', 'status': 'FAILED',
    'reason': 'Order cancelled by admin: Customer requested cancellation',
    'note': None, 'origin': 'ADMIN', 'providerReference': None, 'providerStatus': 'REJECTED',
    'requestedByUserId': 4, 'confirmedByUserId': None, 'confirmedAt': None,
    'createdAt': '2026-12-28T05:20:00Z', 'updatedAt': '2026-12-28T05:20:01Z',
    'paymentProvider': 'FAKE', 'paymentProviderReference': PAYMENT_ONLINE_PAID['providerReference'],
    'escalated': False, 'flagged': False,
}
REFUND_PROCESSING = dict(
    REFUND_FAILED, id=802, status='PROCESSING', reason='Retry after rejected refund',
    providerReference='FAKE-RF-0A1B2C3D4E5F60718293A4B5C6D7E8F9', providerStatus='ACCEPTED',
    createdAt='2026-12-28T05:22:00Z', updatedAt='2026-12-28T05:22:00Z',
)
REFUND_COMPLETED = dict(
    REFUND_PROCESSING, status='COMPLETED', providerStatus='CONFIRMED', note='Refund settled',
    confirmedByUserId=4, confirmedAt='2026-12-28T05:25:00Z', updatedAt='2026-12-28T05:25:00Z',
)
PAYMENT_EVENT = {
    'id': 951, 'provider': 'FAKE', 'providerEventId': 'fake-dedup-7a1c2e3d',
    'eventType': 'PAYMENT_SUCCESS', 'signatureVerified': True,
    'processingResult': 'PAYMENT_CONFIRMED',
    'payload': '{"merchant_id":"1220000","order_id":"CD-20261228-ONL12345","status_code":"2"}',
    'receivedAt': '2026-12-28T05:15:00Z', 'processedAt': '2026-12-28T05:15:00Z',
}
ADMIN_PAYMENT_SUMMARY = {
    'id': 502, 'orderId': 801, 'orderNumber': ONLINE_ORDER['orderNumber'],
    'customerEmail': 'customer@example.com', 'provider': 'FAKE',
    'providerReference': PAYMENT_ONLINE_PAID['providerReference'], 'status': 'PAID',
    'amount': '4850.00', 'currency': 'LKR', 'methodDetail': 'VISA',
    'failureCode': None, 'failureMessage': None, 'paidAt': '2026-12-28T05:15:00Z',
    'refundedAt': None, 'createdAt': '2026-12-28T05:12:00Z', 'updatedAt': '2026-12-28T05:20:01Z',
    'stuck': False, 'refundPending': False, 'chargeback': False,
}
ADMIN_PAYMENT_DETAIL_FAILED_REFUND = dict(
    ADMIN_PAYMENT_SUMMARY,
    redirectUrl=PAYMENT_ONLINE_PENDING['redirectUrl'], providerRefundReference=None,
    order=ADMIN_ORDER_SNAPSHOT, attempts=[PAYMENT_ONLINE_PAID], events=[PAYMENT_EVENT],
    refunds=[dict(REFUND_FAILED, paymentProviderReference=PAYMENT_ONLINE_PAID['providerReference'])],
)
ADMIN_PAYMENT_DETAIL_REFUNDED = dict(
    ADMIN_PAYMENT_DETAIL_FAILED_REFUND, status='REFUNDED',
    providerRefundReference=REFUND_COMPLETED['providerReference'],
    refundedAt='2026-12-28T05:25:00Z', updatedAt='2026-12-28T05:25:00Z',
    refunds=[REFUND_FAILED, REFUND_COMPLETED],
)
ADMIN_PAYMENT_REFUND_PENDING = dict(
    ADMIN_PAYMENT_SUMMARY, status='REFUND_PENDING', refundPending=True,
)
ADMIN_REFUND_DETAIL_FAILED = {
    'refund': REFUND_FAILED,
    'payment': dict(PAYMENT_ONLINE_PAID, methodDetail='VISA'),
    'order': ADMIN_ORDER_SNAPSHOT,
    'history': [
        {'id': 3001, 'action': 'REFUND_REQUESTED', 'actorUserId': 4,
         'actorEmail': 'admin@example.com', 'detail': '{"mode":"API","reasonCode":"ORDER_CANCELLED"}',
         'createdAt': '2026-12-28T05:20:00Z'},
        {'id': 3002, 'action': 'REFUND_REJECTED', 'actorUserId': None,
         'actorEmail': None, 'detail': '{"providerStatus":"REJECTED"}',
         'createdAt': '2026-12-28T05:20:01Z'},
    ],
}

admin_fulfilment = []
admin_fulfilment.append(p3_item(
    'Add item for COD fulfilment order', 'POST', 'cart/items',
    body={'variantId': '{{variantId}}', 'quantity': 1},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "pm.test('bag has one unit', function () { pm.expect(pm.response.json().totalQuantity).to.eql(1); });",
    ),
    examples=[('200 OK', 200, CART_ONE, 'application/json')],
))
admin_fulfilment.append(p3_item(
    'Place COD order for fulfilment', 'POST', 'account/orders',
    headers=[{'key': 'Idempotency-Key', 'value': '{{idempotencyKey}}'}],
    prerequest=fresh_key_script('FULFIL', 'fulfilmentOrderKey'),
    body={'shippingAddressId': '{{addressId}}', 'billingAddressId': None, 'paymentMethod': 'COD'},
    tests=js(
        "pm.test('status is 201 Created', function () { pm.response.to.have.status(201); });",
        "const body = pm.response.json();",
        "pm.test('is PROCESSING with a pending COD payment', function () {",
        "  pm.expect(body.status).to.eql('PROCESSING');",
        "  pm.expect(body.paymentMethod).to.eql('COD');",
        "  pm.expect(body.payment.status).to.eql('PENDING');",
        "});",
        "pm.environment.set('fulfilmentOrderNumber', body.orderNumber);",
        "pm.environment.set('fulfilmentPaymentId', String(body.payment.id));",
    ),
    examples=[('201 Created', 201, dict(COD_ORDER, orderNumber='CD-20261228-FUL12345'), 'application/json')],
))
admin_fulfilment.append(admin(
    'Admin ship COD order (converts reservation to SALE)', 'POST', 'admin/orders/{{fulfilmentOrderNumber}}/ship',
    body={'carrier': 'Lanka Post', 'trackingNumber': 'LP-123456789LK',
          'trackingUrl': 'https://tracking.example.com/LP-123456789LK'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('order is SHIPPED with tracking and SALE stock movement', function () {",
        "  pm.expect(body.status).to.eql('SHIPPED');",
        "  pm.expect(body.carrier).to.eql('Lanka Post');",
        "  pm.expect(body.trackingNumber).to.eql('LP-123456789LK');",
        "  pm.expect(body.shippedAt).to.not.be.null;",
        "  pm.expect(body.stockMovements.some(function (m) { return m.type === 'SALE'; })).to.eql(true);",
        "  const last = body.statusHistory[body.statusHistory.length - 1];",
        "  pm.expect(last.toStatus).to.eql('SHIPPED');",
        "});",
    ),
    examples=[('200 OK', 200, dict(
        COD_ORDER, orderNumber='CD-20261228-FUL12345', status='SHIPPED',
        shippedAt='2026-12-28T05:16:00Z', carrier='Lanka Post',
        trackingNumber='LP-123456789LK', trackingUrl='https://tracking.example.com/LP-123456789LK',
        customer={'userId': 5, 'email': 'customer@example.com', 'firstName': 'Nimali',
                  'lastName': 'Perera', 'phone': '+94771234567'},
        payments=[PAYMENT_COD], refunds=[],
        stockMovements=[{'id': 902, 'variantId': 1, 'type': 'SALE', 'onHandDelta': -2,
                         'reservedDelta': -2, 'reason': 'Shipped order CD-20261228-FUL12345',
                         'actorUserId': 4, 'createdAt': '2026-12-28T05:16:00Z'}]),
        'application/json')],
))
admin_fulfilment.append(admin(
    'Admin deliver COD without cash confirmation returns 400', 'POST',
    'admin/orders/{{fulfilmentOrderNumber}}/deliver',
    body={'codCollected': False},
    tests=js(
        "pm.test('status is 400 Bad Request', function () { pm.response.to.have.status(400); });",
        "const body = pm.response.json();",
        "pm.test('returns VALIDATION_FAILED for codCollected', function () {",
        "  pm.expect(body.code).to.eql('VALIDATION_FAILED');",
        "  pm.expect(body.fieldErrors.some(function (f) { return f.field === 'codCollected'; })).to.eql(true);",
        "});",
    ),
    examples=[('400 Bad Request', 400, problem(
        'VALIDATION_FAILED', 'One or more fields are invalid.',
        [{'field': 'codCollected', 'message': 'Confirm that the cash-on-delivery payment was collected before delivering.'}],
        '/api/v1/admin/orders/CD-20261228-FUL12345/deliver'), 'application/problem+json')],
))
admin_fulfilment.append(admin(
    'Admin deliver COD order with cash collected', 'POST',
    'admin/orders/{{fulfilmentOrderNumber}}/deliver',
    body={'codCollected': True},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('order is DELIVERED and COD payment is PAID with paidAt', function () {",
        "  pm.expect(body.status).to.eql('DELIVERED');",
        "  pm.expect(body.deliveredAt).to.not.be.null;",
        "  const cod = body.payments.filter(function (p) { return p.provider === 'COD'; })[0];",
        "  pm.expect(cod.status).to.eql('PAID');",
        "  pm.expect(cod.paidAt).to.not.be.null;",
        "});",
    ),
    examples=[('200 OK', 200, dict(
        COD_ORDER, orderNumber='CD-20261228-FUL12345', status='DELIVERED',
        shippedAt='2026-12-28T05:16:00Z', deliveredAt='2026-12-28T05:30:00Z',
        carrier='Lanka Post', trackingNumber='LP-123456789LK',
        customer={'userId': 5, 'email': 'customer@example.com', 'firstName': 'Nimali',
                  'lastName': 'Perera', 'phone': '+94771234567'},
        payments=[dict(PAYMENT_COD, status='PAID', paidAt='2026-12-28T05:30:00Z')],
        refunds=[],
        stockMovements=[{'id': 902, 'variantId': 1, 'type': 'SALE', 'onHandDelta': -2,
                         'reservedDelta': -2, 'reason': 'Shipped order CD-20261228-FUL12345',
                         'actorUserId': 4, 'createdAt': '2026-12-28T05:16:00Z'}]),
        'application/json')],
))
admin_fulfilment.append(admin(
    'Fake gateway script refund REJECTED', 'POST', 'fake-gateway/refunds/{{paymentReference}}/outcome',
    body={'outcome': 'REJECTED'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('scripts the next fake refund call to reject', function () {",
        "  pm.expect(body.paymentReference).to.eql(pm.environment.get('paymentReference'));",
        "  pm.expect(body.outcome).to.eql('REJECTED');",
        "});",
    ),
    examples=[('200 OK', 200, {'paymentReference': '{{paymentReference}}', 'outcome': 'REJECTED',
                               'message': 'Refund outcome scripted.'}, 'application/json')],
    description='Local fake adapter only. The next fake refund for this payment reference returns REJECTED so the admin cancellation rejection path can be demonstrated.',
))
admin_fulfilment.append(admin(
    'Admin cancel paid online order (rejected refund returns payment to PAID)', 'POST',
    'admin/orders/{{onlineOrderNumber}}/cancel',
    body={'reason': 'Customer requested cancellation'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('order is CANCELLED and the rejected refund left payment PAID', function () {",
        "  pm.expect(body.status).to.eql('CANCELLED');",
        "  pm.expect(body.cancellationReason).to.eql('Customer requested cancellation');",
        "  pm.expect(body.refunds.length).to.be.at.least(1);",
        "  const refund = body.refunds[body.refunds.length - 1];",
        "  pm.expect(refund.origin).to.eql('ADMIN');",
        "  pm.expect(refund.mode).to.eql('API');",
        "  pm.expect(refund.status).to.eql('FAILED');",
        "  pm.expect(refund.providerStatus).to.eql('REJECTED');",
        "  const online = body.payments.filter(function (p) { return p.provider === 'FAKE'; }).slice(-1)[0];",
        "  pm.expect(online.status).to.eql('PAID');",
        "  pm.environment.set('refundFailedId', String(refund.id));",
        "  pm.environment.set('refundPaymentId', String(refund.paymentId));",
        "  pm.environment.set('refundPaymentReference', online.providerReference);",
        "});",
    ),
    examples=[('200 OK', 200, dict(
        ONLINE_ORDER_PAID, status='CANCELLED', cancelledAt='2026-12-28T05:20:00Z',
        cancellationReason='Customer requested cancellation',
        customer={'userId': 5, 'email': 'customer@example.com', 'firstName': 'Nimali',
                  'lastName': 'Perera', 'phone': '+94771234567'},
        payments=[PAYMENT_ONLINE_PAID], refunds=[REFUND_FAILED],
        stockMovements=[{'id': 903, 'variantId': 1, 'type': 'RELEASE', 'onHandDelta': 0,
                         'reservedDelta': -1, 'reason': 'Cancelled by admin for order CD-20261228-ONL12345',
                         'actorUserId': 4, 'createdAt': '2026-12-28T05:20:00Z'}]),
        'application/json')],
    description='Cancelling a paid online order starts an ADMIN-origin refund after commit. Because the fake gateway was scripted REJECTED, the refund is FAILED and the payment returns to PAID so an admin retry with a fresh Idempotency-Key is possible.',
))

admin_payments = []
admin_payments.append(admin(
    'Admin list payments', 'GET', 'admin/payments', query=[('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns a paged list with stuck and refundPending flags', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.page).to.eql(1);",
        "  body.items.forEach(function (p) {",
        "    pm.expect(p).to.have.property('stuck');",
        "    pm.expect(p).to.have.property('refundPending');",
        "    pm.expect(p).to.have.property('chargeback');",
        "  });",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [ADMIN_PAYMENT_SUMMARY], 'page': 1, 'pageSize': 20,
                               'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
admin_payments.append(admin(
    'Admin filtered payments (provider, status, q)', 'GET', 'admin/payments',
    query=[('status', 'PAID'), ('provider', 'FAKE'), ('q', '{{onlineOrderNumber}}'),
           ('page', '1'), ('pageSize', '10')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "pm.test('returns only matching FLAT/PAID attempts', function () {",
        "  pm.expect(pm.response.json().items.every(function (p) { return p.status === 'PAID'; })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [ADMIN_PAYMENT_SUMMARY], 'page': 1, 'pageSize': 10,
                               'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
admin_payments.append(admin(
    'Admin refund-pending flag filter', 'GET', 'admin/payments',
    query=[('refund-pending', 'true'), ('page', '1'), ('pageSize', '10')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('every returned payment is flagged refundPending', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.items.every(function (p) { return p.refundPending === true; })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [ADMIN_PAYMENT_REFUND_PENDING], 'page': 1, 'pageSize': 10,
                               'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
admin_payments.append(admin(
    'Admin invalid payment status filter returns 400', 'GET', 'admin/payments', query=[('status', 'BOGUS')],
    tests=js(
        "pm.test('status is 400 Bad Request', function () { pm.response.to.have.status(400); });",
        "pm.test('returns VALIDATION_FAILED', function () { pm.expect(pm.response.json().code).to.eql('VALIDATION_FAILED'); });",
    ),
    examples=[('400 Bad Request', 400, problem('VALIDATION_FAILED', 'One or more fields are invalid.',
        [{'field': 'status', 'message': 'Unsupported payment status.'}], '/api/v1/admin/payments'),
        'application/problem+json')],
))
admin_payments.append(admin(
    'Admin payment detail', 'GET', 'admin/payments/{{refundPaymentId}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('detail has order summary, attempts, events and refunds', function () {",
        "  pm.expect(body.order.orderNumber).to.eql(pm.environment.get('onlineOrderNumber'));",
        "  pm.expect(body.order.status).to.eql('CANCELLED');",
        "  pm.expect(body.attempts.length).to.be.at.least(1);",
        "  pm.expect(body.events.length).to.be.at.least(1);",
        "  pm.expect(body.refunds.length).to.be.at.least(1);",
        "  pm.expect(body.refunds[0].status).to.eql('FAILED');",
        "  pm.expect(body.status).to.eql('PAID');",
        "});",
    ),
    examples=[('200 OK', 200, ADMIN_PAYMENT_DETAIL_FAILED_REFUND, 'application/json')],
))
admin_payments.append(admin(
    'Admin unknown payment returns 404', 'GET', 'admin/payments/999999',
    tests=js(
        "pm.test('status is 404 Not Found', function () { pm.response.to.have.status(404); });",
        "pm.test('returns RESOURCE_NOT_FOUND', function () { pm.expect(pm.response.json().code).to.eql('RESOURCE_NOT_FOUND'); });",
    ),
    examples=[('404 Not Found', 404, problem('RESOURCE_NOT_FOUND', 'The payment does not exist.', None,
                                             '/api/v1/admin/payments/999999'), 'application/problem+json')],
))

refunds = []
refunds.append(admin(
    'Admin list refunds', 'GET', 'admin/refunds', query=[('page', '1'), ('pageSize', '20')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('returns a paged refund list', function () {",
        "  pm.expect(body.items).to.be.an('array');",
        "  pm.expect(body.page).to.eql(1);",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [REFUND_FAILED], 'page': 1, 'pageSize': 20,
                               'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
refunds.append(admin(
    'Admin filtered refunds (API, FAILED)', 'GET', 'admin/refunds',
    query=[('status', 'FAILED'), ('mode', 'API'), ('page', '1'), ('pageSize', '10')],
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('every refund matches the API/FAILED filter', function () {",
        "  pm.expect(body.items.every(function (r) { return r.mode === 'API' && r.status === 'FAILED'; })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, {'items': [REFUND_FAILED], 'page': 1, 'pageSize': 10,
                               'totalItems': 1, 'totalPages': 1}, 'application/json')],
))
refunds.append(admin(
    'Admin refund detail', 'GET', 'admin/refunds/{{refundFailedId}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('detail shows the rejected refund, payment back to PAID and audit history', function () {",
        "  pm.expect(String(body.refund.id)).to.eql(pm.environment.get('refundFailedId'));",
        "  pm.expect(body.refund.status).to.eql('FAILED');",
        "  pm.expect(body.refund.origin).to.eql('ADMIN');",
        "  pm.expect(body.payment.status).to.eql('PAID');",
        "  pm.expect(body.order.status).to.eql('CANCELLED');",
        "  pm.expect(body.history.some(function (h) { return h.action === 'REFUND_REJECTED'; })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, ADMIN_REFUND_DETAIL_FAILED, 'application/json')],
))
refunds.append(p3_item(
    'Admin partial refund returns 422', 'POST', 'admin/payments/{{refundPaymentId}}/refunds',
    headers=[{'key': 'Idempotency-Key', 'value': '{{refundPartialKey}}'}],
    prerequest=fresh_key_script('RFPART', 'refundPartialKey'),
    body={'reason': 'Partial request', 'amount': '1.00'},
    tests=js(
        "pm.test('status is 422 Unprocessable Entity', function () { pm.response.to.have.status(422); });",
        "const body = pm.response.json();",
        "pm.test('rejects partial refunds explicitly', function () {",
        "  pm.expect(body.code).to.eql('PARTIAL_REFUND_UNSUPPORTED');",
        "});",
    ),
    examples=[('422 Unprocessable Entity', 422, problem('PARTIAL_REFUND_UNSUPPORTED',
        'Only full refunds are supported for online payments.', None,
        '/api/v1/admin/payments/502/refunds'), 'application/problem+json')],
    description='Phase 4A supports full refunds only. The Idempotency-Key is generated at runtime and never stored.',
))
retry_key_script = js(
    "if (!pm.environment.get('refundRetryKey')) {",
    "  pm.environment.set('refundRetryKey', 'RFRETRY-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8));",
    "}",
)
refunds.append(p3_item(
    'Admin retry full refund with fresh Idempotency-Key', 'POST', 'admin/payments/{{refundPaymentId}}/refunds',
    headers=[{'key': 'Idempotency-Key', 'value': '{{refundRetryKey}}'}],
    prerequest=retry_key_script,
    body={'reason': 'Retry after rejected refund'},
    tests=js(
        "pm.test('status is 202 Accepted', function () { pm.response.to.have.status(202); });",
        "const body = pm.response.json();",
        "pm.test('creates a fresh PROCESSING API refund for the full amount', function () {",
        "  pm.expect(body.status).to.eql('PROCESSING');",
        "  pm.expect(body.mode).to.eql('API');",
        "  pm.expect(body.origin).to.eql('ADMIN');",
        "  pm.expect(String(body.paymentId)).to.eql(pm.environment.get('refundPaymentId'));",
        "  pm.expect(body.amount).to.eql('4850.00');",
        "});",
        "pm.environment.set('retryRefundId', String(body.id));",
    ),
    examples=[('202 Accepted', 202, REFUND_PROCESSING, 'application/json')],
    description='The admin retry uses a new Idempotency-Key generated when the retry action opens; the original cancelled refund key is never reused. The fake gateway default ACCEPTED outcome leaves the refund PROCESSING with payment REFUND_PENDING.',
))
refunds.append(p3_item(
    'Admin replay same refund key and payload', 'POST', 'admin/payments/{{refundPaymentId}}/refunds',
    headers=[{'key': 'Idempotency-Key', 'value': '{{refundRetryKey}}'}],
    body={'reason': 'Retry after rejected refund'},
    tests=js(
        "pm.test('status is 202 Accepted (original refund replayed)', function () { pm.response.to.have.status(202); });",
        "const body = pm.response.json();",
        "pm.test('returns the same refund without creating a second record', function () {",
        "  pm.expect(String(body.id)).to.eql(pm.environment.get('retryRefundId'));",
        "  pm.expect(body.status).to.eql('PROCESSING');",
        "});",
    ),
    examples=[('202 Accepted (replay)', 202, REFUND_PROCESSING, 'application/json')],
))
refunds.append(p3_item(
    'Admin reuse refund key with different payload returns 409', 'POST', 'admin/payments/{{refundPaymentId}}/refunds',
    headers=[{'key': 'Idempotency-Key', 'value': '{{refundRetryKey}}'}],
    body={'reason': 'Different payload with same key'},
    tests=js(
        "pm.test('status is 409 Conflict', function () { pm.response.to.have.status(409); });",
        "pm.test('returns IDEMPOTENCY_KEY_REUSED', function () { pm.expect(pm.response.json().code).to.eql('IDEMPOTENCY_KEY_REUSED'); });",
    ),
    examples=[('409 Conflict', 409, problem('IDEMPOTENCY_KEY_REUSED',
        'This Idempotency-Key was already used with a different request payload.', None,
        '/api/v1/admin/payments/502/refunds'), 'application/problem+json')],
))
refunds.append(admin(
    'Admin confirm refund', 'POST', 'admin/refunds/{{retryRefundId}}/confirm',
    body={'note': 'Refund settled'},
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('refund is COMPLETED with confirmation metadata', function () {",
        "  pm.expect(String(body.id)).to.eql(pm.environment.get('retryRefundId'));",
        "  pm.expect(body.status).to.eql('COMPLETED');",
        "  pm.expect(body.confirmedAt).to.not.be.null;",
        "  pm.expect(body.confirmedByUserId).to.not.be.null;",
        "});",
    ),
    examples=[('200 OK', 200, REFUND_COMPLETED, 'application/json')],
))
refunds.append(admin(
    'Admin confirm refund again returns 409', 'POST', 'admin/refunds/{{retryRefundId}}/confirm',
    body={'note': 'Duplicate'},
    tests=js(
        "pm.test('status is 409 Conflict', function () { pm.response.to.have.status(409); });",
        "pm.test('returns INVALID_STATE_TRANSITION', function () { pm.expect(pm.response.json().code).to.eql('INVALID_STATE_TRANSITION'); });",
    ),
    examples=[('409 Conflict', 409, problem('INVALID_STATE_TRANSITION',
        'A completed refund cannot be confirmed again.', None,
        '/api/v1/admin/refunds/802/confirm'), 'application/problem+json')],
))
refunds.append(admin(
    'Admin payment detail after refund', 'GET', 'admin/payments/{{refundPaymentId}}',
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "const body = pm.response.json();",
        "pm.test('payment is REFUNDED and refunds include the completed retry', function () {",
        "  pm.expect(body.status).to.eql('REFUNDED');",
        "  pm.expect(body.refundPending).to.eql(false);",
        "  pm.expect(body.refundedAt).to.not.be.null;",
        "  pm.expect(body.refunds.some(function (r) { return r.status === 'COMPLETED' && String(r.id) === pm.environment.get('retryRefundId'); })).to.eql(true);",
        "});",
    ),
    examples=[('200 OK', 200, ADMIN_PAYMENT_DETAIL_REFUNDED, 'application/json')],
))
refunds.append(admin(
    'Admin cancel completed refund returns 409', 'POST', 'admin/refunds/{{retryRefundId}}/cancel',
    body={'note': 'Too late'},
    tests=js(
        "pm.test('status is 409 Conflict', function () { pm.response.to.have.status(409); });",
        "pm.test('returns INVALID_STATE_TRANSITION', function () { pm.expect(pm.response.json().code).to.eql('INVALID_STATE_TRANSITION'); });",
    ),
    examples=[('409 Conflict', 409, problem('INVALID_STATE_TRANSITION',
        'Only a REQUESTED or MANUAL_PENDING refund can be cancelled.', None,
        '/api/v1/admin/refunds/802/cancel'), 'application/problem+json')],
))

webhooks = []
webhooks.append(p3_item(
    'Webhook invalid signature returns 400', 'POST', 'webhooks/payments/fake',
    public=True,
    urlencoded=[('merchant_id', '1220000'), ('order_id', '{{onlineOrderNumber}}'),
                ('payment_id', '{{paymentReference}}'), ('payhere_amount', '{{previewGrandTotal}}'),
                ('payhere_currency', 'LKR'), ('status_code', '2'), ('md5sig', 'DEADBEEF')],
    tests=js(
        "pm.test('status is 400 Bad Request', function () { pm.response.to.have.status(400); });",
        "const body = pm.response.json();",
        "pm.test('rejects the signature without changing payment state', function () {",
        "  pm.expect(body.code).to.eql('INVALID_SIGNATURE');",
        "});",
    ),
    examples=[('400 Bad Request', 400, dict(
        problem('INVALID_SIGNATURE', 'The webhook signature could not be verified.', None,
                '/api/v1/webhooks/payments/fake')), 'application/problem+json')],
    description='Public endpoint authenticated by md5sig, not a bearer token. Invalid signatures are recorded for audit with signature_verified=false.',
))
webhooks.append(p3_item(
    'Webhook unknown provider returns 404', 'POST', 'webhooks/payments/payhere',
    public=True,
    urlencoded=[('merchant_id', '1220000'), ('order_id', '{{onlineOrderNumber}}'),
                ('payment_id', '{{paymentReference}}'), ('payhere_amount', '{{previewGrandTotal}}'),
                ('payhere_currency', 'LKR'), ('status_code', '2'), ('md5sig', 'ANY')],
    tests=js(
        "pm.test('status is 404 Not Found', function () { pm.response.to.have.status(404); });",
        "pm.test('returns RESOURCE_NOT_FOUND for an unconfigured provider', function () { pm.expect(pm.response.json().code).to.eql('RESOURCE_NOT_FOUND'); });",
    ),
    examples=[('404 Not Found', 404, problem('RESOURCE_NOT_FOUND', 'The requested payment provider is not configured.', None,
                                             '/api/v1/webhooks/payments/payhere'), 'application/problem+json')],
    description='Only the configured Phase 3 provider (fake) is accepted; the real PayHere adapter is a Phase 4 carry-over.',
))
webhooks.append(p3_item(
    'Signed duplicate webhook is acknowledged without a second transition', 'POST', 'webhooks/payments/fake',
    public=True,
    urlencoded=[('merchant_id', '{{fakeMerchantId}}'), ('order_id', '{{onlineOrderNumber}}'),
                ('payment_id', '{{paymentReference}}'), ('payhere_amount', '{{previewGrandTotal}}'),
                ('payhere_currency', 'LKR'), ('status_code', '2'), ('md5sig', '{{webhookMd5sig}}'),
                ('method', 'VISA'), ('status_message', 'Payment successful')],
    prerequest=js(
        "const merchantId = pm.environment.get('fakeMerchantId') || '1220000';",
        "const secret = pm.environment.get('fakeMerchantSecret');",
        "if (!secret) { throw new Error('Set fakeMerchantSecret in the local Postman environment (dev default: fake-local-merchant-secret).'); }",
        "const amount = pm.environment.get('previewGrandTotal');",
        "const orderId = pm.environment.get('onlineOrderNumber');",
        "const statusCode = '2';",
        "const currency = 'LKR';",
        "const CryptoJS = require('crypto-js');",
        "const secretHash = CryptoJS.MD5(secret).toString().toUpperCase();",
        "const sig = CryptoJS.MD5(merchantId + orderId + amount + currency + statusCode + secretHash).toString().toUpperCase();",
        "pm.environment.set('webhookMd5sig', sig);",
    ),
    tests=js(
        "pm.test('status is 200 OK', function () { pm.response.to.have.status(200); });",
        "pm.test('duplicate notification is acknowledged with OK', function () { pm.expect(pm.response.json().status).to.eql('OK'); });",
    ),
    examples=[('200 OK', 200, {'status': 'OK'}, 'application/json')],
    description='Replays the exact signed notification for the already-PAID retried attempt. The dedup digest matches the earlier fake-gateway simulation, so the event is recorded once and the payment stays PAID. Requires fakeMerchantId (1220000) and fakeMerchantSecret in the active Postman environment; md5sig is computed at runtime and never stored.',
))

addresses_folder = OrderedDict([
    ('name', 'Addresses'),
    ('description', 'Customer Sri Lankan address book (Sections 4.2 and 7.3). Requires a CUSTOMER or ADMIN access token from Authentication > Login. Saves addressId for checkout and creates/deletes a second address so the default invariant stays intact.'),
    ('item', addresses),
])
cart_folder = OrderedDict([
    ('name', 'Cart'),
    ('description', 'Customer cart with server-recalculated pricing and stock warnings (Section 7.5). Requires variantId from the Catalogue folder and a customer access token. Ends with an empty bag for the checkout folder.'),
    ('item', cart),
])
checkout_folder = OrderedDict([
    ('name', 'Checkout and Orders'),
    ('description', 'Server-priced preview, idempotent COD and ONLINE placement, history, detail, cancellation, fake-gateway success notification and payment retry (Sections 6.3-6.6, 7.6, 9.10). Saves codOrderNumber, onlineOrderNumber, paymentReference, previewGrandTotal and onlineRedirectUrl. Idempotency keys are generated per attempt at runtime and never stored in the collection.'),
    ('item', checkout),
])
admin_orders_folder = OrderedDict([
    ('name', 'Admin Orders'),
    ('description', 'Admin order queue and detail (Sections 7.14 and 10.6). Requires an ADMIN access token from Authentication > Login. Phase 4A adds the Admin Fulfilment folder for shipping, delivery and cancellation.'),
    ('item', admin_orders),
])
admin_fulfilment_folder = OrderedDict([
    ('name', 'Admin Fulfilment'),
    ('description', 'Admin ship (reservations converted to SALE), COD deliver with required cash-collected confirmation, and cancellation of a paid online order with a rejected refund retry path (Sections 7.14, 9.6 and 9.7). Requires an ADMIN access token and the local fake gateway. Saves fulfilmentOrderNumber, refundFailedId, refundPaymentId and refundPaymentReference.'),
    ('item', admin_fulfilment),
])
admin_payments_folder = OrderedDict([
    ('name', 'Admin Payments'),
    ('description', 'Admin payment monitoring list with status/provider/date/q/stuck/refund-pending filters and payment detail with order summary, attempts, processed webhook event timeline and refunds (Sections 7.15 and 9.8). Requires an ADMIN access token.'),
    ('item', admin_payments),
])
refunds_folder = OrderedDict([
    ('name', 'Refunds'),
    ('description', 'Admin refund list, detail, partial-refund 422 guard, full refund retry with a fresh Idempotency-Key, same-key replay and key-reuse 409, confirmation and completed-refund cancellation guard (Section 7.15). Requires an ADMIN access token. Tokens and Idempotency-Keys are generated at runtime, never stored.'),
    ('item', refunds),
])
webhooks_folder = OrderedDict([
    ('name', 'Payment webhooks'),
    ('description', 'Public signature-verified, idempotent gateway notifications (Sections 7.8, 9.3 and 9.4). No bearer token is used; md5sig signs the raw form body. The local environment needs fakeMerchantId=1220000 and fakeMerchantSecret (see README) for the signed duplicate replay.'),
    ('item', webhooks),
])

catalogue_folder = OrderedDict([
    ('name', 'Catalogue'),
    ('description', 'Public catalogue, media and admin catalogue endpoints (Sections 7.4, 7.10, 7.11). Admin requests use Authorization: Bearer {{accessToken}}; sign in as an ADMIN first through Authentication > Login (the token is saved at runtime, never stored here). Requests are ordered for a Collection Run: categories, colours, sizes, draft product, colours/variants/images, publish, public reads and inventory follow-ups. The image upload uses docs/postman/fixtures/sample-product.png relative to the repository root. Catalogue-side saved variables include categoryId, colorId, sizeId, productId, productColorId, variantId, imageId, productSlug, colorSlug and sizeCode.'),
    ('item', catalogue),
])
inventory_folder = OrderedDict([
    ('name', 'Inventory'),
    ('description', 'Admin inventory stock view, adjustments and append-only ledger (Section 7.12). Requires an ADMIN access token from Authentication > Login and the variantId created in the Catalogue folder.'),
    ('item', inventory),
])

# Replace existing generated folders; keep stable order.
managed = ('Addresses', 'Cart', 'Checkout and Orders', 'Admin Orders', 'Admin Fulfilment',
           'Admin Payments', 'Refunds', 'Payment webhooks', 'Catalogue', 'Inventory')
col['item'] = [f for f in col['item'] if f['name'] not in managed]
col['item'].extend([addresses_folder, cart_folder, checkout_folder, admin_orders_folder,
                    admin_fulfilment_folder, admin_payments_folder, refunds_folder,
                    webhooks_folder, catalogue_folder, inventory_folder])
order = ['Authentication', 'Account', 'Addresses', 'Cart', 'Checkout and Orders',
         'Admin Orders', 'Admin Fulfilment', 'Admin Payments', 'Refunds',
         'Payment webhooks', 'Catalogue', 'Inventory', 'Health']
col['item'].sort(key=lambda f: order.index(f['name']) if f['name'] in order else 99)

col['info']['description'] = (
    'Couzy Drezz API workspace for Phase 1 identity, Phase 2 catalogue, media and inventory, '
    'Phase 3 cart, addresses, checkout, orders, payments, admin orders and webhooks, and '
    'Phase 4A admin fulfilment, payment administration and refunds against the fake gateway. '
    'Tokens, cookies and credentials are supplied through environment or runtime variables, never stored in this collection. '
    'Folders are organised per module: Authentication, Account, Addresses, Cart, Checkout and Orders, '
    'Admin Orders, Admin Fulfilment, Admin Payments, Refunds, Payment webhooks, Catalogue, Inventory and Health. '
    'Run Authentication > Login with an ADMIN account before Catalogue, Inventory, Admin Orders, Admin Fulfilment, Admin Payments and Refunds, and with a '
    'CUSTOMER account before Addresses, Cart and Checkout and Orders: Login saves accessToken at runtime. '
    'The refresh token travels only in the HttpOnly refresh_token cookie; refresh and logout additionally require X-Requested-With and an allowlisted Origin. '
    'The signed webhook replay computes md5sig at runtime from fakeMerchantSecret in the local Postman environment.'
)

with open(COL, 'w', encoding='utf-8', newline='\n') as fh:
    json.dump(col, fh, indent=2, ensure_ascii=False)
    fh.write('\n')

print('folders:', [(f['name'], len(f['item'])) for f in col['item']])
