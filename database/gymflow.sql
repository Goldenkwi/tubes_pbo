-- Database GymFlow. Import file ini dulu sebelum menjalankan aplikasi.
CREATE DATABASE IF NOT EXISTS gymflow;
USE gymflow;

-- data user / autentikasi: petugas yang boleh login
CREATE TABLE users (
  id INT AUTO_INCREMENT PRIMARY KEY,
  email VARCHAR(100) NOT NULL UNIQUE,
  name VARCHAR(100) NOT NULL,
  password_hash VARCHAR(64) NOT NULL
);

-- data master
CREATE TABLE members (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL,
  phone VARCHAR(20) NOT NULL UNIQUE,
  joined_at DATE NOT NULL
);

CREATE TABLE membership_plans (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(100) NOT NULL UNIQUE,
  type VARCHAR(50) NOT NULL,
  price INT NOT NULL,
  duration_months INT NOT NULL,
  is_active BOOLEAN NOT NULL
);

-- data transaksi
-- plan_name dan amount disalin dari paket waktu dibeli, jadi riwayat
-- gak ikut berubah kalau nama atau harga paketnya diubah
CREATE TABLE payments (
  id INT AUTO_INCREMENT PRIMARY KEY,
  member_id INT NOT NULL,
  plan_id INT NOT NULL,
  user_id INT NOT NULL,
  plan_name VARCHAR(100) NOT NULL,
  method VARCHAR(20) NOT NULL,
  reference VARCHAR(100) NOT NULL,
  amount INT NOT NULL,
  paid_at DATETIME NOT NULL,
  start_date DATE NOT NULL,
  end_date DATE NOT NULL,
  FOREIGN KEY (member_id) REFERENCES members(id),
  FOREIGN KEY (plan_id) REFERENCES membership_plans(id),
  FOREIGN KEY (user_id) REFERENCES users(id)
);

-- data awal
INSERT INTO users (email, name, password_hash) VALUES
  ('admin@gym.com', 'Admin Gym', SHA2('admin123', 256));

INSERT INTO membership_plans (name, type, price, duration_months, is_active) VALUES
  ('Bulanan', 'Reguler', 150000, 1, TRUE),
  ('3 Bulan', 'Reguler', 400000, 3, TRUE),
  ('Tahunan', 'VIP', 1500000, 12, TRUE);
