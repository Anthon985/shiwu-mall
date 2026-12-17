ALTER TABLE users ADD COLUMN archived INTEGER NOT NULL DEFAULT 0 CHECK(archived IN (0,1));
CREATE TABLE sellers(userId TEXT PRIMARY KEY REFERENCES users(id));
CREATE VIEW accounts AS SELECT u.id,u.username,u.salt,u.hash,u.createdAt,u.enabled,
 CASE WHEN s.userId IS NULL THEN u.role ELSE 'seller' END role
 FROM users u LEFT JOIN sellers s ON s.userId=u.id WHERE u.archived=0;
ALTER TABLE products ADD COLUMN sellerId TEXT REFERENCES sellers(userId);
ALTER TABLE orders ADD COLUMN sellerId TEXT REFERENCES sellers(userId);
ALTER TABLE orders ADD COLUMN batchId TEXT;
ALTER TABLE items ADD COLUMN category TEXT;
UPDATE items SET category=(SELECT c.name FROM products p JOIN categories c ON c.id=p.categoryId WHERE p.id=items.productId);
CREATE INDEX store_products ON products(sellerId);
CREATE INDEX store_orders ON orders(sellerId,createdAt);
CREATE INDEX batch_orders ON orders(userId,batchId);
CREATE TABLE addresses(
 id TEXT PRIMARY KEY, userId TEXT NOT NULL REFERENCES users(id),
 name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL,
 preferred INTEGER NOT NULL CHECK(preferred IN (0,1))
);
CREATE INDEX user_addresses ON addresses(userId);
CREATE UNIQUE INDEX preferred_address ON addresses(userId) WHERE preferred=1;
PRAGMA user_version=2;
