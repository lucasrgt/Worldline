package example;

import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.test;

public final class ArtifactsSpec extends PlaytestSpec {
    @Override protected void define() {
        test("attaches text", context -> {
            context.attach("note.txt", "author-owned diagnostic"); expect(true).toBeTrue();
        });
        test("exposes artifact directory", context -> expect(context.artifactDirectory())
                .notToBeNull());
    }
}
