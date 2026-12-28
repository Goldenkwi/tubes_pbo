-- Database GymFlow. Import file ini dulu sebelum menjalankan aplikasi.
CREATE DATABASE IF NOT EXISTS gymflow;
USE gymflow;

-- data user / autentikasi
CREATE TABLE users (
  id INT AUTO_INCREMENT PRIMARY KEY,
  email VARCHAR(100) NOT NULL UNIQUE,
  name VARCHAR(100) NOT NULL,
  password_hash VARCHAR(64) NOT NULL,
  role ENUM('admin', 'user') NOT NULL
);

CREATE TABLE members (
  id INT AUTO_INCREMENT PRIMARY KEY,
  user_id INT NOT NULL UNIQUE,
  joined_at DATE NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- data master
CREATE TABLE membership_plans (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL UNIQUE,
  type VARCHAR(50) NOT NULL,
  price INT NOT NULL,
  duration_months INT NOT NULL,
  is_active BOOLEAN NOT NULL
);

-- masa aktif member, satu member cuma punya satu
CREATE TABLE memberships (
  id INT AUTO_INCREMENT PRIMARY KEY,
  member_id INT NOT NULL UNIQUE,
  membership_plan_id INT NOT NULL,
  start_date DATE NOT NULL,
  end_date DATE NOT NULL,
  status VARCHAR(20) NOT NULL,
  FOREIGN KEY (member_id) REFERENCES members(id),
  FOREIGN KEY (membership_plan_id) REFERENCES membership_plans(id)
);

-- data transaksi
-- kolom snapshot = salinan paket waktu dibeli, jadi invoice lama
-- gak ikut berubah kalau harga paketnya diubah admin
CREATE TABLE invoices (
  id INT AUTO_INCREMENT PRIMARY KEY,
  member_id INT NOT NULL,
  membership_plan_id INT NOT NULL,
  invoice_number VARCHAR(50) NOT NULL UNIQUE,
  plan_name_snapshot VARCHAR(100) NOT NULL,
  amount INT NOT NULL,
  duration_months_snapshot INT NOT NULL,
  status VARCHAR(20) NOT NULL,
  issued_at DATETIME NOT NULL,
  due_at DATETIME NOT NULL,
  paid_at DATETIME NULL,
  FOREIGN KEY (member_id) REFERENCES members(id),
  FOREIGN KEY (membership_plan_id) REFERENCES membership_plans(id)
);

CREATE TABLE payments (
  id INT AUTO_INCREMENT PRIMARY KEY,
  invoice_id INT NOT NULL,
  recorded_by_user_id INT NULL,
  method VARCHAR(20) NOT NULL,
  provider VARCHAR(50) NULL,
  provider_reference VARCHAR(100) NULL,
  amount INT NOT NULL,
  status VARCHAR(20) NOT NULL,
  paid_at DATETIME NULL,
  FOREIGN KEY (invoice_id) REFERENCES invoices(id),
  FOREIGN KEY (recorded_by_user_id) REFERENCES users(id)
);

-- data awal
INSERT INTO users (email, name, password_hash, role) VALUES
  ('admin@gym.com', 'Admin Gym', SHA2('admin123', 256), 'admin');

INSERT INTO membership_plans (name, type, price, duration_months, is_active) VALUES
  ('Bulanan', 'Reguler', 150000, 1, TRUE),
  ('3 Bulan', 'Reguler', 400000, 3, TRUE),
  ('Tahunan', 'VIP', 1500000, 12, TRUE);
