-- V5__catalog_reference_data.sql
-- Phase 2 reference data only (Architecture Plan v1.2, Sections 4.3, 11.3, 12.8):
-- colours, sizes (adult, children's and one-size) and the top-level departments.
-- No sample products are created here.

SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;

INSERT INTO colors (id, name, slug, hex_code, is_active, created_at, updated_at) VALUES
    (1, 'Black', 'black', '#1A1A1A', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (2, 'White', 'white', '#F8F6F1', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (3, 'Blush', 'blush', '#F4C7C3', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (4, 'Sage', 'sage', '#B7C9AE', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (5, 'Butter', 'butter', '#F3E2A9', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (6, 'Lilac', 'lilac', '#D6C6EC', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (7, 'Pastel Pink', 'pastel-pink', '#F7D4DC', TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));

INSERT INTO sizes (id, code, label, display_order, is_active, created_at, updated_at) VALUES
    (1, 'XS', 'Extra Small', 10, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (2, 'S', 'Small', 20, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (3, 'M', 'Medium', 30, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (4, 'L', 'Large', 40, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (5, 'XL', 'Extra Large', 50, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (6, 'XXL', 'Double Extra Large', 60, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (7, '2-3Y', '2-3 years', 70, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (8, '4-5Y', '4-5 years', 80, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (9, '6-7Y', '6-7 years', 90, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (10, '8-9Y', '8-9 years', 100, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (11, '10-11Y', '10-11 years', 110, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (12, '12-13Y', '12-13 years', 120, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (13, 'OS', 'One Size', 130, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));

INSERT INTO categories (id, parent_id, name, slug, description, display_order, is_active, created_at, updated_at) VALUES
    (1, NULL, 'Men', 'men', 'Everyday essentials and considered layers for men.', 10, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (2, NULL, 'Women', 'women', 'Easy silhouettes, pastel ease and pieces made to be re-worn.', 20, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
    (3, NULL, 'Kids', 'kids', 'Soft, hard-wearing favourites for little ones.', 30, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
