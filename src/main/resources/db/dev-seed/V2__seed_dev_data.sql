-- ============================================================================
-- Collectioneer PostgreSQL Database Migration
-- V2__seed_dev_data.sql: Seed Data for Local Development & Testing
-- Password for all seed users is 'secret123'
-- Hash generated with BCrypt (12 rounds): $2a$12$G1c7dG38yT7UfG0h4g6nqeYV256oJq9/bL7XWvV0G9gY9p8g/a3jO
-- ============================================================================

-- Seed Users
INSERT INTO users (id, username, email, password_hash, name, avatar_url, bio, location, role, member_since)
VALUES
(1, 'collector_prime', 'diego@collectioneer.art', '$2a$12$G1c7dG38yT7UfG0h4g6nqeYV256oJq9/bL7XWvV0G9gY9p8g/a3jO', 'Diego Soto', 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&w=400&q=80', 'Coleccionista de consolas retro japonesas y figuras de ciencia ficción de los años 80-90.', 'Lima, Perú', 'ROLE_USER', CURRENT_TIMESTAMP - INTERVAL '2 years'),
(2, 'galaxy_builder', 'builder@galaxy.art', '$2a$12$G1c7dG38yT7UfG0h4g6nqeYV256oJq9/bL7XWvV0G9gY9p8g/a3jO', 'Galaxy Builder', 'https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?auto=format&fit=crop&w=400&q=80', 'Entusiasta de sets vintage de Star Wars y Lego UCS.', 'Arequipa, Perú', 'ROLE_USER', CURRENT_TIMESTAMP - INTERVAL '1 year'),
(3, 'poke_vault', 'vault@poke.art', '$2a$12$G1c7dG38yT7UfG0h4g6nqeYV256oJq9/bL7XWvV0G9gY9p8g/a3jO', 'Poke Vault', 'https://images.unsplash.com/photo-1500648767791-00dcc994a43e?auto=format&fit=crop&w=400&q=80', 'Cartas graduadas PSA/BGS de Pokémon y Magic de primera edición.', 'Cusco, Perú', 'ROLE_USER', CURRENT_TIMESTAMP - INTERVAL '6 months'),
(4, 'horology_master', 'master@horology.art', '$2a$12$G1c7dG38yT7UfG0h4g6nqeYV256oJq9/bL7XWvV0G9gY9p8g/a3jO', 'Horology Master', 'https://images.unsplash.com/photo-1472099645785-5658abf4ff4e?auto=format&fit=crop&w=400&q=80', 'Piezas mecánicas de época y cronógrafos clásicos.', 'Trujillo, Perú', 'ROLE_USER', CURRENT_TIMESTAMP - INTERVAL '3 months'),
(5, 'retro_hunter', 'hunter@retro.art', '$2a$12$G1c7dG38yT7UfG0h4g6nqeYV256oJq9/bL7XWvV0G9gY9p8g/a3jO', 'Retro Hunter', 'https://images.unsplash.com/photo-1519085360753-af0119f7cbe7?auto=format&fit=crop&w=400&q=80', 'Cazador de cartuchos y portátiles Game Boy.', 'Lima, Perú', 'ROLE_USER', CURRENT_TIMESTAMP - INTERVAL '8 months')
ON CONFLICT (id) DO NOTHING;

SELECT setval('users_id_seq', (SELECT MAX(id) FROM users));

-- Seed Communities
INSERT INTO communities (id, name, description, image_url, founder_id, member_count, post_count)
VALUES
(1, 'Retro Gaming Perú', 'Comunidad dedicada a la preservación, intercambio y tasación de consolas y cartuchos clásicos (NES, SNES, N64, Sega).', '/assets/collectibles/games/retro-console.svg', 1, 1420, 384),
(2, 'Lego & Sci-Fi Collectors', 'Espacio para entusiastas de sets vintage de Star Wars, Space Classic y figuras UCS de colección.', '/assets/collectibles/figures/collector-figure.svg', 2, 890, 195),
(3, 'TCG Grail Keepers', 'Cartas graduadas PSA/BGS de Pokémon, Magic: The Gathering y Yu-Gi-Oh! de primera edición.', '/assets/collectibles/cards/pokemon-card.svg', 3, 2310, 612),
(4, 'Vintage Horology & Relojes Mecánicos', 'Piezas mecánicas de época, cronógrafos de los 60s y 70s, restauración y trazabilidad histórica.', '/assets/collectibles/watches/mechanical-watch.svg', 4, 640, 120)
ON CONFLICT (id) DO NOTHING;

SELECT setval('communities_id_seq', (SELECT MAX(id) FROM communities));

-- Seed Community Memberships
INSERT INTO community_members (community_id, user_id)
VALUES
(1, 1), (1, 5),
(2, 1), (2, 2),
(3, 3),
(4, 4)
ON CONFLICT DO NOTHING;

-- Seed Collectibles
INSERT INTO collectibles (id, owner_id, community_id, name, description, estimated_value, category, era_year, condition_estimated, primary_image_url, is_linked_to_process, active_auction_id, rating, review_count, completeness)
VALUES
(101, 1, 1, 'The Legend of Zelda: Ocarina of Time (N64 CIB Gold Cartridge)', 'Edición coleccionista con caja original completa, manual ilustrado y folleto de precauciones intacto. Cartucho dorado v1.0 con cánticos originales sin censura. Estado de conservación excepcional para conservadores exigentes.', 850.00, 'Videojuegos Retro', 1998, 9.4, '/assets/collectibles/games/retro-console.svg', true, 501, 4.90, 18, ARRAY['Caja original', 'Manual intacto', 'Bandeja interna de cartón', 'Folleto de advertencias']),
(102, 2, 2, 'LEGO Star Wars UCS Imperial Star Destroyer 75252', 'Set definitivo Ultimate Collector Series de 4784 piezas. Incluye minifiguras exclusivas, placa informativa de exhibición y base reforzada. Sellado de fábrica en su caja de despacho original.', 3200.00, 'Lego & Sets', 2019, 9.8, '/assets/collectibles/figures/collector-figure.svg', true, 502, 5.00, 9, ARRAY['Sellado de fábrica (MISB)', 'Caja de envío exterior', 'Manual de lujo']),
(103, 3, 3, 'Charizard Base Set 1st Edition Shadowless (PSA 8.5 NM-MT+)', 'Santo grial del coleccionismo Pokémon. Holograma sin arañazos, centrado 55/45 casi perfecto y esquinas prístinas. Certificado y encapsulado herméticamente por PSA.', 6500.00, 'TCG & Cartas', 1999, 8.5, '/assets/collectibles/cards/pokemon-card.svg', false, NULL, 4.80, 31, ARRAY['Cápsula PSA certificada', 'Sello holográfico de seguridad']),
(104, 4, 4, 'Seiko 6139-6002 "Pogue" Chronograph Automatic 1974', 'Primer cronógrafo automático en el espacio. Esfera amarilla original sin decoloración, bisel Pepsi pepita intacto y movimiento 6139B recientemente revisado con amplitud de 240°.', 2900.00, 'Relojería Vintage', 1974, 8.9, '/assets/collectibles/watches/mechanical-watch.svg', false, NULL, 4.90, 14, ARRAY['Brazalete Stelux original', 'Eslabones extra']),
(105, 1, 1, 'Super Mario 64 (N64 Japan First Print CIB)', 'Edición japonesa original lanzada junto al Nintendo 64 en 1996. Arte de portada icónico exclusivo japonés. Manual a todo color con ilustraciones de Shigeru Miyamoto.', 480.00, 'Videojuegos Retro', 1996, 9.1, '/assets/collectibles/games/retro-console.svg', false, NULL, 4.70, 8, ARRAY['Caja original japonesa', 'Manual', 'Insert plástico']),
(106, 5, 1, 'Game Boy Color Pokémon Special Pikachu Edition CIB', 'Consola portátil temática en caja original. Pantalla sin rayones ni pixeles muertos, número de serie coincidente en consola y certificado de garantía.', 1250.00, 'Videojuegos Retro', 1999, 9.3, '/assets/collectibles/games/retro-console.svg', true, 503, 4.90, 22, ARRAY['Caja original', 'Consola', 'Bandeja de cartón', 'Manuales', 'Baterías de época'])
ON CONFLICT (id) DO NOTHING;

SELECT setval('collectibles_id_seq', (SELECT MAX(id) FROM collectibles));

-- Seed Media Assets
INSERT INTO media_assets (id, collectible_id, uploader_id, media_name, media_url, content_type)
VALUES
(1, 101, 1, 'front.jpg', 'https://images.unsplash.com/photo-1607604276583-eef5d076aa5f?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(2, 101, 1, 'box_spine.jpg', 'https://images.unsplash.com/photo-1550745165-9bc0b252726f?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(3, 101, 1, 'cartridge_pins.jpg', 'https://images.unsplash.com/photo-1592840496694-26d035b52b48?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(4, 102, 2, 'lego_box.jpg', 'https://images.unsplash.com/photo-1585366119957-e9730b6d0f60?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(5, 103, 3, 'charizard_slab.jpg', 'https://images.unsplash.com/photo-1613771404784-3a5686aa2be3?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(6, 104, 4, 'seiko_dial.jpg', 'https://images.unsplash.com/photo-1509048191080-d2984bad6ae5?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(7, 105, 1, 'mario64.jpg', 'https://images.unsplash.com/photo-1592840496694-26d035b52b48?auto=format&fit=crop&w=1200&q=85', 'image/jpeg'),
(8, 106, 5, 'gbc_box.jpg', 'https://images.unsplash.com/photo-1531525645387-7f14be1bdbbd?auto=format&fit=crop&w=1200&q=85', 'image/jpeg')
ON CONFLICT (id) DO NOTHING;

SELECT setval('media_assets_id_seq', (SELECT MAX(id) FROM media_assets));

-- Seed Auctions
INSERT INTO auctions (id, collectible_id, community_id, auctioneer_id, starting_price, current_highest_bid, bid_count, deadline, is_open, version)
VALUES
(501, 101, 1, 1, 500.00, 780.00, 4, CURRENT_TIMESTAMP + INTERVAL '14 hours', true, 0),
(502, 102, 2, 2, 2000.00, 2850.00, 3, CURRENT_TIMESTAMP + INTERVAL '5 hours', true, 0),
(503, 106, 1, 5, 800.00, 1120.00, 2, CURRENT_TIMESTAMP + INTERVAL '48 hours', true, 0)
ON CONFLICT (id) DO NOTHING;

SELECT setval('auctions_id_seq', (SELECT MAX(id) FROM auctions));

-- Seed Bids
INSERT INTO bids (id, auction_id, bidder_id, amount, created_at)
VALUES
(1, 501, 2, 500.00, CURRENT_TIMESTAMP - INTERVAL '20 hours'),
(2, 501, 3, 620.00, CURRENT_TIMESTAMP - INTERVAL '12 hours'),
(3, 501, 5, 750.00, CURRENT_TIMESTAMP - INTERVAL '4 hours'),
(4, 501, 1, 780.00, CURRENT_TIMESTAMP - INTERVAL '35 minutes'),
(5, 502, 1, 2000.00, CURRENT_TIMESTAMP - INTERVAL '18 hours'),
(6, 502, 4, 2400.00, CURRENT_TIMESTAMP - INTERVAL '8 hours'),
(7, 502, 1, 2850.00, CURRENT_TIMESTAMP - INTERVAL '50 minutes'),
(8, 503, 3, 800.00, CURRENT_TIMESTAMP - INTERVAL '8 hours'),
(9, 503, 1, 1120.00, CURRENT_TIMESTAMP - INTERVAL '15 minutes')
ON CONFLICT (id) DO NOTHING;

SELECT setval('bids_id_seq', (SELECT MAX(id) FROM bids));

-- Seed Posts
INSERT INTO posts (id, community_id, author_id, title, content, likes_count, comments_count, created_at)
VALUES
(201, 1, 1, 'Guía de Verificación: Cómo detectar cajas de Nintendo 64 repro vs originales', '## Guía de Verificación de Autenticidad en Cajas N64

Las reproducciones modernas de cajas de N64 han inundado el mercado en los últimos 3 años. Aquí comparto los 4 puntos críticos para inspección visual directa:

1. **Gris del cartón interior:** Las cajas auténticas de Nintendo en América y Japón usaban pulpa reciclada de color café grisáceo mate. Las reproducciones usan cartón blanco o laminado brillante.
2. **Brillo y textura exterior:** La caja original tiene un barnizado semi-mate con micro-poros visibles con lupa de 10x.
3. **Pestañas laterales:** Observa el troquelado de las pestañas inferiores; en las originales el corte es limpio y recto, en las repro suele tener rebabas de corte láser.
4. **Registro de tintas:** En el logotipo "Seal of Quality", el texto dorado debe ser una quinta tinta sólida, nunca una trama CMYK de puntos amarillos y negros.', 64, 2, CURRENT_TIMESTAMP - INTERVAL '48 hours'),
(202, 2, 2, 'Mi nueva adquisición: Stormtrooper Helmet 1980 Vintage Kenner', 'Después de 5 años buscando una pieza que no tuviera el plástico amarilleado por rayos UV, por fin llegó esta gema a la colección. 100% libre de químicos restauradores (sin retrobright). Mantener el polímero original intacto es clave para el valor histórico de la pieza.', 38, 0, CURRENT_TIMESTAMP - INTERVAL '72 hours')
ON CONFLICT (id) DO NOTHING;

SELECT setval('posts_id_seq', (SELECT MAX(id) FROM posts));

-- Seed Comments
INSERT INTO comments (id, author_id, target_type, target_id, body, created_at)
VALUES
(301, 3, 'POST', 201, 'Excelente artículo. El detalle del sello de calidad con quinta tinta es la prueba definitiva que nunca falla.', CURRENT_TIMESTAMP - INTERVAL '24 hours'),
(302, 5, 'POST', 201, '¿Has notado alguna diferencia en los gramajes de las cajas japonesas respecto a las americanas?', CURRENT_TIMESTAMP - INTERVAL '18 hours'),
(303, 3, 'COLLECTIBLE', 101, '¿El manual incluye la tarjeta de registro con número de serie?', CURRENT_TIMESTAMP - INTERVAL '10 hours')
ON CONFLICT (id) DO NOTHING;

SELECT setval('comments_id_seq', (SELECT MAX(id) FROM comments));

-- Seed Reviews
INSERT INTO reviews (id, collectible_id, reviewer_id, rating, content, created_at)
VALUES
(401, 101, 2, 5, 'El estado del cartucho y de la caja dorada supera las fotografías. Empaque antibalas y despacho inmediato. Vendedor 100% de élite.', CURRENT_TIMESTAMP - INTERVAL '40 hours'),
(402, 101, 3, 5, 'Pieza de museo. Autenticidad contrastada con microscopio.', CURRENT_TIMESTAMP - INTERVAL '15 hours')
ON CONFLICT (id) DO NOTHING;

SELECT setval('reviews_id_seq', (SELECT MAX(id) FROM reviews));
