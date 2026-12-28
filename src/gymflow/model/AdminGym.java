package gymflow.model;

public class AdminGym extends User {

  public AdminGym(int id, String nama, String email) {
    super(id, nama, email);
  }

  @Override
  public String getRole() {
    return "admin";
  }
}
