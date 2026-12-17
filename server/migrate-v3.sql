ALTER TABLE users ADD COLUMN uid TEXT;
UPDATE users SET uid='sw'||(100000+rowid);
CREATE UNIQUE INDEX public_uid ON users(uid);
ALTER TABLE users ADD COLUMN nickname TEXT NOT NULL DEFAULT '';
ALTER TABLE users ADD COLUMN avatar TEXT NOT NULL DEFAULT '';
UPDATE users SET nickname=username WHERE archived=0;
ALTER TABLE addresses ADD COLUMN region TEXT NOT NULL DEFAULT '';
ALTER TABLE addresses ADD COLUMN tag TEXT NOT NULL DEFAULT '';
ALTER TABLE products ADD COLUMN specs TEXT NOT NULL DEFAULT '[]';

ALTER TABLE cart RENAME TO cart_old;
CREATE TABLE cart(
 userId TEXT NOT NULL REFERENCES users(id), productId TEXT NOT NULL REFERENCES products(id),
 quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 99), checked INTEGER NOT NULL CHECK(checked IN (0,1)),
 spec TEXT NOT NULL DEFAULT '', PRIMARY KEY(userId,productId,spec)
);
INSERT INTO cart SELECT *,'' FROM cart_old ORDER BY rowid;
DROP TABLE cart_old;
ALTER TABLE items RENAME TO items_old;
CREATE TABLE items(
 orderId TEXT NOT NULL REFERENCES orders(id), productId TEXT NOT NULL REFERENCES products(id),
 name TEXT NOT NULL, image TEXT NOT NULL, subtitle TEXT NOT NULL, price INTEGER NOT NULL CHECK(price>=0),
 quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 99), subtotal INTEGER NOT NULL CHECK(subtotal=price*quantity),
 category TEXT, spec TEXT NOT NULL DEFAULT '', PRIMARY KEY(orderId,productId,spec)
);
INSERT INTO items SELECT *,'' FROM items_old ORDER BY rowid;
DROP TABLE items_old;
CREATE TABLE claims(
 id TEXT PRIMARY KEY, orderId TEXT NOT NULL, productId TEXT NOT NULL, spec TEXT NOT NULL,
 kind TEXT NOT NULL CHECK(kind IN ('退货','换货')), reason TEXT NOT NULL, note TEXT NOT NULL,
 stage TEXT NOT NULL CHECK(stage IN ('待处理','已同意','已拒绝','已办结')), createdAt TEXT NOT NULL,
 FOREIGN KEY(orderId,productId,spec) REFERENCES items(orderId,productId,spec)
);
CREATE UNIQUE INDEX claim_item ON claims(orderId,productId,spec) WHERE stage<>'已拒绝';
CREATE INDEX claims_by_order ON claims(orderId);
CREATE TABLE messages(
 id INTEGER PRIMARY KEY, claimId TEXT NOT NULL REFERENCES claims(id),
 actor TEXT NOT NULL, body TEXT NOT NULL, createdAt TEXT NOT NULL
);
CREATE INDEX claim_messages ON messages(claimId,id);
PRAGMA user_version=3;
