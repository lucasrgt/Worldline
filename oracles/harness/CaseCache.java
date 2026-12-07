import java.nio.file.Path;

/**
 * The shared result cache: one object per PASS, {@code results/SUITE/KEY}, holding the ledger line of the
 * run that produced it. A key hashes every input of its case ({@link CaseKeys}), so a PASS recorded under a
 * key on any host or VM holds for every tree with that key, and a run takes it instead of replaying the case.
 * Only PASS is shared: a FLAKY or FAIL case always runs again. An object is created once and never replaced,
 * so a cache entry can only say what one real run observed.
 */
final class CaseCache {
  private final CaseStore store;

  CaseCache(CaseStore store) {
    this.store = store;
  }

  /** The cache of {@link CaseStore#ENV}, or null when no store is configured. */
  static CaseCache configured(Path root) {
    CaseStore store = CaseStore.configured(root);
    return store == null ? null : new CaseCache(store);
  }

  static String path(String suite, String key) {
    return "results/" + suite.replaceAll("[^A-Za-z0-9.+-]", "-") + "/" + key;
  }

  /** The cached PASS of case {@code id} under {@code key}, or null; a malformed object is ignored. */
  CaseLedger.Entry lookup(String suite, String key, String id) {
    try {
      String text = store.get(path(suite, key));
      if (text == null) return null;
      CaseLedger.Entry entry = CaseLedger.Entry.parse(text.endsWith("\n")
          ? text.substring(0, text.length() - 1) : text);
      boolean holds = entry.id().equals(id) && entry.key().equals(key) && entry.result().equals(CaseLedger.PASS);
      return holds ? entry : null;
    } catch (Exception error) {
      System.err.println("case cache: lookup of " + id + " failed: " + error.getMessage());
      return null;
    }
  }

  /** Publishes a PASS; an existing object for the key is kept. A store failure never fails the case. */
  void publish(String suite, CaseLedger.Entry entry) {
    if (!entry.result().equals(CaseLedger.PASS)) throw new IllegalArgumentException("only PASS is cached");
    try {
      store.create(path(suite, entry.key()), entry.line() + "\n");
    } catch (Exception error) {
      System.err.println("case cache: publish of " + entry.id() + " failed: " + error.getMessage());
    }
  }
}
