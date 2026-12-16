import com.mzcod.tacticalmovement.client.npc.FakePlayerRule;

/**
 * Self-check for FakePlayerRule (which players are a server plugin's NPCs, drawn the plain Minecraft way). Package-less on
 * purpose: run with the rule's source on the source path. Throws on failure, prints "OK FakePlayerRule" when it passes.
 */
public class FakePlayerRuleCheck {
	public static void main(String[] args) {
		String fails = FakePlayerRule.check();
		if (!fails.isEmpty()) {
			throw new AssertionError("\n" + fails);
		}
		System.out.println("OK FakePlayerRule");
	}
}
