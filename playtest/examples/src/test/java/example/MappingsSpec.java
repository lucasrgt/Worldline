package example;

import org.lazuria.playtest.SemanticSelector;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class MappingsSpec extends PlaytestSpec {
    @Override protected void define() {
        test("exposes evidence", context -> expect(entity("b1.7.3:pig").evidence()).toEqual("M141"));
        test("exposes access", context -> expect(item("b1.7.3:diamond_sword").access())
                .toEqual(SemanticSelector.Access.READ_ONLY));
    }
}
