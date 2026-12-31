CREATE TABLE zwada_meta (
    id INT PRIMARY KEY,
    schema_version INT NOT NULL
);

CREATE TABLE app_user (
    id INT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    salt VARBINARY(16) NOT NULL,
    password_hash VARBINARY(32) NOT NULL,
    iterations INT NOT NULL,
    is_admin BOOLEAN NOT NULL
);

CREATE TABLE customer (
    id INT AUTO_INCREMENT PRIMARY KEY,
    customer_name VARCHAR(100) NOT NULL,
    phone VARCHAR(24) NOT NULL,
    location VARCHAR(200) NOT NULL,
    revision INT NOT NULL DEFAULT 0
);

CREATE TABLE meal (
    id INT AUTO_INCREMENT PRIMARY KEY,
    meal_name VARCHAR(100) NOT NULL,
    meal_size VARCHAR(40) NOT NULL,
    meal_type VARCHAR(50) NOT NULL,
    meal_price DECIMAL(12,2) NOT NULL CHECK (meal_price > 0),
    description VARCHAR(300) NOT NULL DEFAULT '',
    photo MEDIUMBLOB,
    revision INT NOT NULL DEFAULT 0,
    UNIQUE (meal_name, meal_size)
);

CREATE TABLE meal_category (
    id INT AUTO_INCREMENT PRIMARY KEY,
    meal_id INT NOT NULL,
    category_desc VARCHAR(100) NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    UNIQUE (meal_id, category_desc),
    FOREIGN KEY (meal_id) REFERENCES meal(id) ON DELETE CASCADE
);

CREATE TABLE job (
    id INT AUTO_INCREMENT PRIMARY KEY,
    job_name VARCHAR(80) NOT NULL UNIQUE,
    job_salary DECIMAL(12,2) NOT NULL CHECK (job_salary >= 0),
    description VARCHAR(300) NOT NULL DEFAULT '',
    revision INT NOT NULL DEFAULT 0
);

CREATE TABLE restaurant_section (
    id INT AUTO_INCREMENT PRIMARY KEY,
    section_name VARCHAR(80) NOT NULL UNIQUE,
    equipment VARCHAR(200) NOT NULL DEFAULT '',
    revision INT NOT NULL DEFAULT 0
);

CREATE TABLE employee (
    id INT AUTO_INCREMENT PRIMARY KEY,
    fname VARCHAR(60) NOT NULL,
    lname VARCHAR(60) NOT NULL,
    employment_date DATE NOT NULL,
    section_id INT NOT NULL,
    job_id INT NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    FOREIGN KEY (section_id) REFERENCES restaurant_section(id),
    FOREIGN KEY (job_id) REFERENCES job(id)
);

CREATE TABLE employee_phone (
    id INT AUTO_INCREMENT PRIMARY KEY,
    employee_id INT NOT NULL,
    phone VARCHAR(24) NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    UNIQUE (employee_id, phone),
    FOREIGN KEY (employee_id) REFERENCES employee(id) ON DELETE CASCADE
);

CREATE TABLE supplier (
    id INT AUTO_INCREMENT PRIMARY KEY,
    supplier_name VARCHAR(100) NOT NULL UNIQUE,
    revision INT NOT NULL DEFAULT 0
);

CREATE TABLE supplier_phone (
    id INT AUTO_INCREMENT PRIMARY KEY,
    supplier_id INT NOT NULL,
    phone VARCHAR(24) NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    UNIQUE (supplier_id, phone),
    FOREIGN KEY (supplier_id) REFERENCES supplier(id) ON DELETE CASCADE
);

CREATE TABLE supply (
    id INT AUTO_INCREMENT PRIMARY KEY,
    supplier_id INT NOT NULL,
    section_id INT NOT NULL,
    item VARCHAR(100) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    supplied_on DATE NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    FOREIGN KEY (supplier_id) REFERENCES supplier(id),
    FOREIGN KEY (section_id) REFERENCES restaurant_section(id)
);

CREATE TABLE orders (
    id INT AUTO_INCREMENT PRIMARY KEY,
    customer_id INT NOT NULL,
    order_date DATE NOT NULL,
    order_status VARCHAR(24) NOT NULL CHECK (order_status IN ('Pending','Preparing','Ready','Completed','Cancelled')),
    payment_method VARCHAR(10) NOT NULL CHECK (payment_method IN ('Cash','Visa')),
    amount_paid DECIMAL(12,2) NOT NULL CHECK (amount_paid >= 0),
    total_price DECIMAL(12,2) NOT NULL CHECK (total_price > 0),
    revision INT NOT NULL DEFAULT 0,
    CHECK (payment_method <> 'Visa' OR amount_paid <= total_price),
    FOREIGN KEY (customer_id) REFERENCES customer(id)
);

CREATE TABLE order_meal (
    id INT AUTO_INCREMENT PRIMARY KEY,
    order_id INT NOT NULL,
    meal_id INT NOT NULL,
    meal_name VARCHAR(100) NOT NULL,
    meal_size VARCHAR(40) NOT NULL,
    quantity INT NOT NULL CHECK (quantity BETWEEN 1 AND 9999),
    price_per_unit DECIMAL(12,2) NOT NULL CHECK (price_per_unit > 0),
    special_instructions VARCHAR(300) NOT NULL DEFAULT '',
    subtotal DECIMAL(12,2) GENERATED ALWAYS AS (quantity * price_per_unit),
    FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    FOREIGN KEY (meal_id) REFERENCES meal(id)
);

CREATE TABLE delivery (
    id INT AUTO_INCREMENT PRIMARY KEY,
    order_id INT NOT NULL UNIQUE,
    employee_id INT NOT NULL,
    deliver_status VARCHAR(30) NOT NULL CHECK (deliver_status IN ('Assigned','Out for delivery','Delivered','Failed')),
    deliver_date DATE NOT NULL,
    revision INT NOT NULL DEFAULT 0,
    FOREIGN KEY (order_id) REFERENCES orders(id),
    FOREIGN KEY (employee_id) REFERENCES employee(id)
);

INSERT INTO zwada_meta (id, schema_version) VALUES (1, 2);
