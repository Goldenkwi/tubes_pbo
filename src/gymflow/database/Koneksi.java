package gymflow.database;

import com.mysql.cj.jdbc.MysqlDataSource;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

public class Koneksi {
  private final MysqlDataSource dataSource = new MysqlDataSource();

  public Connection getConnection() throws SQLException {
    // password MySQL tiap laptop beda, jadi di simpan di file db.properties
    Properties setting = new Properties();
    File file = new File("db.properties");
    if (file.exists()) {
      try {
        FileReader reader = new FileReader(file);
        setting.load(reader);
        reader.close();
      } catch (IOException e) {
        System.out.println("db.properties gagal dibaca: " + e.getMessage());
      }
    }

    // nilai kedua dipakai kalau file nya gak ada
    dataSource.setUrl(setting.getProperty("url", "jdbc:mysql://localhost:3306/gymflow?serverTimezone=Asia/Jakarta"));
    dataSource.setUser(setting.getProperty("user", "root"));
    dataSource.setPassword(setting.getProperty("password", ""));
    return dataSource.getConnection();
  }
}
