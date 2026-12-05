-- sample-data.sql — demo data for the multi-user rental tracker.
--
-- What this is: four users who each list items and rent from each other, so every
-- screen has something to show without hand-entering data. Not required to run the app.
--
-- Prerequisite: the tables must already exist. The app creates them on start-up,
-- so run the app once (and exit) before loading this into a new database file.
--
-- Load it from the project folder:
--     sqlite3 data/multiUser.db < sample-data.sql
-- Reset: delete the database file, run the app once to recreate the tables, then load this again.
-- Loading it twice into the same database fails on the item and rental ids, which is expected.
--
-- Assumptions:
--   - Integer ids from 1, as AUTOINCREMENT hands them out in a new database.
--   - created_at is left to the database default, so it isn't inserted.

-- Users 1-4. Every sample user logs in with the password: password123
-- (stored as a bcrypt $2b$ hash, which the app's password4j hasher verifies).
-- OR IGNORE: if you already registered through the app, your row is kept and the sample
-- user with that id (or username) is skipped, so you take over that user's items and rentals.
INSERT OR IGNORE INTO users (id, username, password) VALUES
  (1, 'liisa',  '$2b$12$cZ8/mGzSMeSDzDoDOHzrt.nYnyGtgkWmEzd6kAJOvwwM681Su6BSq'),
  (2, 'meelis', '$2b$12$cZ8/mGzSMeSDzDoDOHzrt.nYnyGtgkWmEzd6kAJOvwwM681Su6BSq'),
  (3, 'marili', '$2b$12$cZ8/mGzSMeSDzDoDOHzrt.nYnyGtgkWmEzd6kAJOvwwM681Su6BSq'),
  (4, 'siim',   '$2b$12$cZ8/mGzSMeSDzDoDOHzrt.nYnyGtgkWmEzd6kAJOvwwM681Su6BSq');

-- 24 items across all four users. Status adds up per owner:
--   liisa  (1): items 1-14,  6 available, 6 rented, 2 unlisted (her lists all run past one page)
--   meelis (2): items 15-18, 2 available, 1 rented, 1 unlisted
--   marili (3): items 19-21, 2 available, 1 rented
--   siim   (4): items 22-24, 2 available, 1 rented
-- Browse listings shows other people's available items: 6 for liisa, 10 for everyone else.
INSERT INTO listed_items (item_id, owner_id, item_name, description, cost_per_day, status) VALUES
  (1,  1, 'Ladder',          '6-step aluminium ladder',   5, 'available'),
  (2,  1, 'Drill',           'Cordless hammer drill',     4, 'rented'),
  (3,  1, 'Tent',            '4-person dome tent',        8, 'unlisted'),
  (4,  1, 'Pressure washer', 'Electric, 110 bar',         7, 'available'),
  (5,  1, 'Sander',          'Random orbital sander',     3, 'available'),
  (6,  1, 'Chainsaw',        'Petrol, 40cm bar',          9, 'rented'),
  (7,  1, 'Gazebo',          '3x3m pop-up gazebo',        6, 'available'),
  (8,  1, 'Wheelbarrow',     '90L builder''s barrow',     2, 'available'),
  (9,  1, 'Hedge trimmer',   'Electric, 60cm blade',      4, 'available'),
  (10, 1, 'Tile cutter',     'Manual, 600mm',             5, 'rented'),
  (11, 1, 'Cement mixer',    '120L drum',                12, 'rented'),
  (12, 1, 'Scaffold tower',  '4m working height',        15, 'rented'),
  (13, 1, 'Generator',       'Petrol, 2.2kW',            10, 'rented'),
  (14, 1, 'Jigsaw',          'Corded, variable speed',    3, 'unlisted'),
  (15, 2, 'Circular saw',    '190mm blade, with guide',   5, 'available'),
  (16, 2, 'Kayak',           'Sit-on-top, paddle included', 20, 'available'),
  (17, 2, 'Router',          '1/2 inch plunge router',    6, 'rented'),
  (18, 2, 'Snow blower',     'Petrol, 56cm',             18, 'unlisted'),
  (19, 3, 'Projector',       'Full HD, HDMI',            12, 'available'),
  (20, 3, 'Sewing machine',  'Mechanical, 20 stitches',   7, 'available'),
  (21, 3, 'Camping stove',   'Two burners, gas',          4, 'rented'),
  (22, 4, 'Bike trailer',    'Two-seat child trailer',    6, 'available'),
  (23, 4, 'Paddle board',    'Inflatable, with pump',    15, 'available'),
  (24, 4, 'Leaf blower',     'Cordless, two batteries',   5, 'rented');

-- One active rental for every rented item, with different due dates (so confirm-a-return
-- paginates and its sort-by-due-date shows), plus two closed rentals for history.
-- Nobody rents their own item, and everyone is both an owner and a renter:
--   liisa's items are out with meelis, marili and siim, and liisa rents from meelis and siim.
INSERT INTO rentals (rental_id, item_id, renter_id, start_time, end_time, returned_at, status) VALUES
  (1,  2,  2, '2026-06-16 14:30', '2026-06-19 14:30', NULL,               'active'),
  (2,  6,  3, '2026-06-17 09:00', '2026-06-20 09:00', NULL,               'active'),
  (3,  10, 4, '2026-06-15 12:00', '2026-06-18 12:00', NULL,               'active'),
  (4,  11, 2, '2026-06-18 10:00', '2026-06-22 10:00', NULL,               'active'),
  (5,  12, 3, '2026-06-14 08:00', '2026-06-17 08:00', NULL,               'active'),
  (6,  13, 4, '2026-06-17 16:00', '2026-06-21 16:00', NULL,               'active'),
  (7,  1,  4, '2026-06-01 10:00', '2026-06-05 10:00', '2026-06-05 12:10', 'closed'),
  (8,  17, 1, '2026-06-15 10:00', '2026-06-19 10:00', NULL,               'active'),
  (9,  21, 4, '2026-06-16 18:00', '2026-06-18 18:00', NULL,               'active'),
  (10, 24, 1, '2026-06-17 07:30', '2026-06-20 07:30', NULL,               'active'),
  (11, 15, 3, '2026-06-02 09:00', '2026-06-04 09:00', '2026-06-04 08:45', 'closed');
