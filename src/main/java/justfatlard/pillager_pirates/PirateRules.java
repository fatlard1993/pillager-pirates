package justfatlard.pillager_pirates;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

/** What an operator can switch off, once there are guns to do it with. */
public final class PirateRules {
	private PirateRules() {}

	/** Whether a moored ship fires on players who come near. */
	public static GameRule<Boolean> FIRE_ON_PLAYERS;
	/** Whether a sloop ever comes in to attack a village or a tradeship. */
	public static GameRule<Boolean> ATTACK_VILLAGES;

	public static void register() {
		FIRE_ON_PLAYERS = rule("ships_fire_on_players");
		ATTACK_VILLAGES = rule("ships_attack_villages");
	}

	private static GameRule<Boolean> rule(String name) {
		return GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS)
			.buildAndRegister(Identifier.fromNamespaceAndPath(PillagerPirates.MOD_ID, name));
	}
}
