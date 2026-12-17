CREATE TABLE users(
 id TEXT PRIMARY KEY, username TEXT NOT NULL COLLATE NOCASE UNIQUE,
 salt TEXT NOT NULL, hash TEXT NOT NULL, createdAt TEXT NOT NULL,
 role TEXT NOT NULL CHECK(role IN ('admin','user')), enabled INTEGER NOT NULL DEFAULT 1 CHECK(enabled IN (0,1))
);
CREATE TABLE sessions(token TEXT PRIMARY KEY, userId TEXT NOT NULL REFERENCES users(id), expires INTEGER NOT NULL);
CREATE INDEX session_user ON sessions(userId);
CREATE TABLE categories(id TEXT PRIMARY KEY, name TEXT UNIQUE NOT NULL, sort INTEGER NOT NULL CHECK(sort BETWEEN 0 AND 999));
CREATE TABLE products(
 id TEXT PRIMARY KEY, categoryId TEXT REFERENCES categories(id), name TEXT NOT NULL, subtitle TEXT NOT NULL,
 description TEXT NOT NULL, material TEXT NOT NULL, image TEXT NOT NULL,
 price INTEGER NOT NULL CHECK(price BETWEEN 0 AND 999999999), active INTEGER NOT NULL DEFAULT 1,
 deleted INTEGER NOT NULL DEFAULT 0, CHECK(deleted=1 OR categoryId IS NOT NULL)
);
CREATE TABLE cart(
 userId TEXT REFERENCES users(id) NOT NULL, productId TEXT REFERENCES products(id) NOT NULL,
 quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 99), checked INTEGER NOT NULL CHECK(checked IN (0,1)),
 PRIMARY KEY(userId,productId)
);
CREATE TABLE orders(
 id TEXT PRIMARY KEY, userId TEXT NOT NULL REFERENCES users(id), requestId TEXT UNIQUE NOT NULL,
 createdAt TEXT NOT NULL, status TEXT NOT NULL CHECK(status IN ('已提交','已发货','已完成','已取消')),
 total INTEGER NOT NULL CHECK(total>=0), name TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL,
 company TEXT, tracking TEXT, cancelReason TEXT
);
CREATE INDEX user_orders ON orders(userId,createdAt DESC);
CREATE TABLE items(
 orderId TEXT NOT NULL REFERENCES orders(id), productId TEXT NOT NULL REFERENCES products(id),
 name TEXT NOT NULL, image TEXT NOT NULL, subtitle TEXT NOT NULL, price INTEGER NOT NULL CHECK(price>=0),
 quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 99), subtotal INTEGER NOT NULL CHECK(subtotal=price*quantity),
 PRIMARY KEY(orderId,productId)
);
CREATE TABLE history(
 id INTEGER PRIMARY KEY, orderId TEXT NOT NULL REFERENCES orders(id), status TEXT NOT NULL, at TEXT NOT NULL, actor TEXT NOT NULL
);
CREATE INDEX order_events ON history(orderId,id);
PRAGMA user_version=1;
