package college.invictus.data;

/** A persisted record cannot be used safely. Never replace it with a default or expose its contents. */
public final class StoredDataException extends IllegalStateException {
  public StoredDataException(String record) {
    super("Could not verify stored " + record + ".");
  }
}
