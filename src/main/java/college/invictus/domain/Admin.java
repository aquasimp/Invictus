package college.invictus.domain;

public final class Admin extends Organiser {
  public Admin(long id, String name, String email) {
    super(id, name, email);
  }

  @Override
  public String deskPath() {
    return "/admin";
  }

  @Override
  public String deskLabel() {
    return "Administration";
  }

  @Override
  public String roleLabel() {
    return "Admin";
  }
}
