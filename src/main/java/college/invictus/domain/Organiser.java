package college.invictus.domain;

public sealed class Organiser extends Account permits Admin {
  public Organiser(long id, String name, String email) {
    super(id, name, email);
  }

  @Override
  public String deskPath() {
    return "/organiser";
  }

  @Override
  public String deskLabel() {
    return "Organiser desk";
  }

  @Override
  public String roleLabel() {
    return "Organiser";
  }
}
