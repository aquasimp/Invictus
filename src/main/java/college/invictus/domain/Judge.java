package college.invictus.domain;

public final class Judge extends Account {
  public Judge(long id, String name, String email) {
    super(id, name, email);
  }

  @Override
  public String deskPath() {
    return "/judge";
  }

  @Override
  public String deskLabel() {
    return "Judge queue";
  }

  @Override
  public String roleLabel() {
    return "Judge";
  }
}
