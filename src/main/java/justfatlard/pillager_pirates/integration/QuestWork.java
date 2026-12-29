package justfatlard.pillager_pirates.integration;

import justfatlard.village_quests.api.QuestGivers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.AbstractVillager;

/** Whether anybody has business with a villager in Village Quests. Only reached with that mod installed. */
final class QuestWork {
	private QuestWork() {}

	static boolean involves(ServerLevel level, AbstractVillager villager) {
		return level.getServer().getPlayerList().getPlayers().stream().anyMatch(player -> QuestGivers.involves(player, villager.getUUID()));
	}
}
