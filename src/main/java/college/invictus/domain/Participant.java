package college.invictus.domain;

public final class Participant extends Account {
  public Participant(long id, String name, String email) {
    super(id, name, email);
  }

  @Override
  public String deskPath() {
    return "/participant";
  }

  @Override
  public String deskLabel() {
    return "My workspace";
  }

  @Override
  public String roleLabel() {
    return "Participant";
  }
}
