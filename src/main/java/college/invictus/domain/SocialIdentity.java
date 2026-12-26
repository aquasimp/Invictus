package college.invictus.domain;

/** A provider profile verified on the server. Never bind this from form parameters. */
public record SocialIdentity(String provider, String subject, String email, String name) {
  public SocialIdentity {
    subject = Rules.text(subject, "Account reference", 255);
    email = Rules.email(email);
    name = name == null ? "" : name.strip();
  }
}
