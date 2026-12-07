package college.invictus.domain;

/** The signed-in identity. Password hashes never enter a view or session. */
public abstract sealed class Account permits Organiser, Participant, Judge {
  private final long id;
  private final String name;
  private final String email;

  protected Account(long id, String name, String email) {
    this.id = id;
    this.name = name;
    this.email = email;
  }

  public final long id() {
    return id;
  }

  public final String name() {
    return name;
  }

  public final String email() {
    return email;
  }

  public abstract String deskPath();

  public abstract String deskLabel();

  public abstract String roleLabel();
}
