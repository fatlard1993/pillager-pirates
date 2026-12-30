package justfatlard.pillager_pirates.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import justfatlard.block_cannon.CannonBlockEntity;
import justfatlard.block_cannon.CannonShot;
import justfatlard.block_cannon.Shots;
import justfatlard.pillager_pirates.integration.Raids;
import justfatlard.pillager_pirates.ship.ShipType;
import justfatlard.pillager_pirates.worldgen.PirateShipPiece;
import justfatlard.village_quests.VillageQuests;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The guns of a moored ship, then an attack from her coming in to her slipping away. Names Block Cannon, so only loaded with it. */
final class Attack {
	private static final String RAIDER = "pillager-pirates-justfatlard.raider";
	private static final int DAY = 24000;

	private static int shots;
	/** Whose water is watched for being loaded, and in how many ticks it was. */
	private static Attack letGo;
	private static int lookedAt;
	private static int broughtBack;

	static {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof CannonShot) shots++;
		});
		// After the attack's own look at the level each tick, so land that asked for would still be there.
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (letGo == null || level.dimension() != Level.OVERWORLD) return;
			lookedAt++;
			if (letGo.loaded(level) > 0) broughtBack++;
		});
	}

	private final GunsAndRaids game;
	private final BlockPos quay;

	Attack(GunsAndRaids game) {
		this.game = game;
		this.quay = game.quay;
	}

	void run() {
		moored();
		blame();
		attacked();
	}

	// --- At her moorings ---

	private void moored() {
		BlockPos berth = quay.offset(26, -1, 0);
		game.run(level -> PirateShipPiece.launch(level, ShipType.SLOOP, berth, Rotation.NONE, 7));
		game.context.waitTicks(40);
		game.check("a sloop has a loaded gun each side", game.get(level -> guns(level).size() == 2 && guns(level).stream().noneMatch(CannonBlockEntity::isEmpty)), "guns " + game.get(level -> guns(level).size()));
		game.run(level -> player().teleportTo(quay.getX() + 4.5, quay.getY(), quay.getZ() + 0.5));
		game.face(Direction.EAST);
		game.check("she leaves a creative player alone", !fires(400), "she fired");
		game.world.getServer().runCommand("gamerule pillager-pirates-justfatlard:ships_fire_on_players false");
		game.world.getServer().runCommand("gamemode survival @a");
		game.world.getServer().runCommand("effect give @a minecraft:resistance infinite 4 true");
		game.check("and everybody, with the rule off", !fires(400), "she fired");
		game.world.getServer().runCommand("gamerule pillager-pirates-justfatlard:ships_fire_on_players true");
		game.check("she fires on a player who comes near", fires(400), "no shot in twenty seconds");
		game.check("her rail and deck are whole after it", game.get(level -> guns(level).size()) == 2, "a gun is gone");
		game.world.getServer().runCommand("gamemode creative @a");
		game.run(level -> {
			level.getEntitiesOfClass(Entity.class, new AABB(quay).inflate(90), each -> !(each instanceof ServerPlayer)).forEach(Entity::discard);
			PirateShipPiece.clearAway(level, ShipType.SLOOP, berth, Rotation.NONE, 7);
		});
		game.context.waitTicks(5);
		Map<BlockPos, BlockState> left = game.get(game::water);
		game.check("a ship cleared away leaves only water", left.isEmpty(), left.size() + " blocks left, such as " + left.entrySet().stream().findFirst());
		String afloat = game.get(level -> afloat(level).toString());
		game.check("and nothing afloat", afloat.equals("[]"), afloat);
	}

	/** What floats where a ship was, but for what was fired. */
	private List<ItemStack> afloat(ServerLevel level) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(quay.offset(30, 0, 0)).inflate(26)).stream().map(ItemEntity::getItem)
			.filter(each -> !each.is(Items.STONE) && !each.is(Items.GRAVEL)).toList();
	}

	// --- Whose fault it is ---

	/** A villager and a golem killed by a pirate's shot, with a player standing by, cost that player nothing. */
	private void blame() {
		if (!FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) return;
		BlockPos bell = quay.offset(-6, 0, 0);
		game.run(level -> level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState()));
		boolean village = game.until(700, level -> {
			var found = VillageQuests.getVillageManager().findNearestVillage(level, bell);
			return found != null && found.getCenter().equals(bell);
		});
		game.check("there is a village to lose standing with", village, "the bell made none");
		if (!village) return;
		// Village Quests looks up which village somebody is at no more than every five seconds.
		game.context.waitTicks(120);
		game.world.getServer().runCommand("gamemode survival @a");
		game.run(level -> player().teleportTo(bell.getX() + 0.5, bell.getY(), bell.getZ() + 3.5));
		for (EntityType<? extends Mob> type : List.of(EntityTypes.VILLAGER, EntityTypes.IRON_GOLEM)) {
			String what = type == EntityTypes.VILLAGER ? "villager" : "golem";
			int byPirate = shotDead(type, bell, true);
			game.check("a " + what + " shot by a pirate costs nobody standing", byPirate == 200, "200 became " + byPirate);
			int byPlayer = shotDead(type, bell, false);
			game.check("the same shot by the player does", byPlayer < 200, "a " + what + " left it at " + byPlayer);
		}
		game.run(level -> level.setBlockAndUpdate(bell, Blocks.AIR.defaultBlockState()));
		game.world.getServer().runCommand("gamemode creative @a");
	}

	/** The player's standing, from 200, once a shot has killed one of these. */
	private int shotDead(EntityType<? extends Mob> type, BlockPos bell, boolean pirate) {
		game.run(level -> {
			VillageQuests.getReputationManager().setReputation(player(), bell, 200);
			Mob victim = stand(level, type, bell.offset(0, 0, -6));
			victim.setHealth(1);
			Mob gunner = stand(level, EntityTypes.PILLAGER, bell.offset(0, 0, 2));
			Shots.fire(level, pirate ? gunner : player(), new ItemStack(Items.STONE), 4, Vec3.atBottomCenterOf(bell.offset(0, 0, -1)).add(0, 1.2, 0), 180, 0);
		});
		boolean dead = game.until(100, level -> level.getEntitiesOfClass(LivingEntity.class, new AABB(bell).inflate(12), each -> each.getType() == type && each.isAlive()).isEmpty());
		game.context.waitTicks(5);
		int left = game.get(level -> VillageQuests.getReputationManager().getReputation(player(), bell));
		game.run(level -> level.getEntitiesOfClass(Mob.class, new AABB(bell).inflate(20)).forEach(Entity::discard));
		return dead ? left : -1;
	}

	// --- An attack ---

	private void attacked() {
		game.run(level -> player().teleportTo(quay.getX() - 14.5, quay.getY(), quay.getZ() + 0.5));
		game.world.getServer().runCommand("gamemode survival @a");
		game.face(Direction.WEST);
		List<Villager> folk = game.get(level -> {
			List<Villager> all = new ArrayList<>();
			for (int i = 0; i < 6; i++) all.add((Villager) stand(level, EntityTypes.VILLAGER, quay.offset(6, 0, i * 4 - 10)));
			return all;
		});
		Villager mark = folk.get(2);

		boolean came = tries(folk);
		game.check("a sloop comes in", came, "there was nowhere she would lie");
		if (!came) return;
		// Seen from here on, so that she is still there when the attack is over.
		game.face(Direction.EAST);
		game.check("nobody dies before she opens fire", game.get(level -> {
			Villager early = (Villager) stand(level, EntityTypes.VILLAGER, quay.offset(-4, 0, 0));
			boolean lived = struck(level, early);
			early.discard();
			return lived;
		}), "a villager died in the warning");
		int hands = game.get(level -> raiders(level).size());
		game.check("with her crew and her guns", hands >= 3 && game.get(level -> guns(level).size()) == 2, hands + " hands");
		game.check("a second does not come while she is here", !game.get(level -> Raids.attack(level, mark)), "she came");

		game.check("her guns are quiet at first", !fires(400), "she fired");
		later(1200);
		game.check("then she opens fire", fires(800), "no shot in forty seconds");
		game.check("and hits somebody", game.until(2400, level -> folk.stream().anyMatch(each -> each.getHealth() < each.getMaxHealth())), "nobody was hurt in two minutes");
		game.check("no block of the place is broken", game.get(level -> {
			for (BlockPos at : BlockPos.betweenClosed(quay.offset(-20, -1, -28), quay.offset(10, -1, 28))) if (!level.getBlockState(at).is(Blocks.STONE)) return false;
			return true;
		}), "there is a hole in the quay");

		boolean standing = game.get(level -> folk.stream().allMatch(LivingEntity::isAlive));
		game.check("they are all alive to try it on", standing, "one had died already");
		if (standing) {
			Villager named = folk.get(1);
			Villager child = folk.get(3);
			game.run(level -> {
				named.setCustomName(Component.literal("Odile"));
				named.addTag("pillager-pirates-justfatlard.named");
				child.setBaby(true);
			});
			game.check("one somebody named lives through it", game.get(level -> struck(level, named)), "they died");
			game.check("so does a child", game.get(level -> struck(level, child)), "they died");
			game.check("and a trader somebody named", game.get(level -> {
				WanderingTrader trader = (WanderingTrader) stand(level, EntityTypes.WANDERING_TRADER, quay.offset(-4, 0, 0));
				trader.addTag("pillager-pirates-justfatlard.named");
				boolean lived = struck(level, trader);
				trader.discard();
				return lived;
			}), "they died");
			game.check("one villager can die", !game.get(level -> struck(level, folk.get(4))), "nobody can");
		}
		game.context.waitTicks(5);
		game.check("and that is the last", game.get(level -> folk.stream().filter(LivingEntity::isAlive).allMatch(each -> struck(level, each))), "another died");
		game.check("not a trader either", game.get(level -> {
			WanderingTrader trader = (WanderingTrader) stand(level, EntityTypes.WANDERING_TRADER, quay.offset(-4, 0, 0));
			boolean lived = struck(level, trader);
			trader.discard();
			return lived;
		}), "a trader died after a villager had");
		game.context.waitTicks(40);
		game.check("she has what she came for and stops firing", !fires(400), "she fired again");

		game.context.waitTicks(60);
		game.check("she stays while somebody watches", !game.get(level -> guns(level).isEmpty()), "she went before their eyes");
		game.face(Direction.WEST);
		game.check("she is gone when nobody does", game.until(200, level -> guns(level).isEmpty() && raiders(level).isEmpty()), "she is still there");
		Map<BlockPos, BlockState> left = game.get(game::water);
		game.check("and leaves nothing behind", left.isEmpty(), left.size() + " blocks left, such as " + left.entrySet().stream().findFirst());
		String goods = game.get(level -> afloat(level).toString());
		game.check("not even what was in her chests", goods.equals("[]"), goods);

		later(9 * DAY);
		game.check("none comes back within ten days", !game.get(level -> Raids.attack(level, mark(folk))), "she came");
		later(DAY + 100);
		game.check("one may after", game.until(200, level -> Raids.attack(level, mark(folk))), "she never came");
		game.run(level -> raiders(level).forEach(each -> each.kill(level)));
		game.context.waitTicks(60);
		// Anything still counted as an attack would be called off by this, and slip away.
		villages(false);
		game.context.waitTicks(100);
		game.check("a ship whose crew is beaten stays", game.get(level -> guns(level).size()) == 2, "she went");

		restore();
		later(11 * DAY);
		game.check("nobody comes with the rule off", !tries(folk), "she came");
		restore();
		later(11 * DAY);
		villages(true);
		game.face(Direction.EAST);
		game.check("nobody comes while somebody is looking", !tries(folk), "she came");
		game.face(Direction.WEST);
		game.check("though she would have, unseen", tries(folk), "there was nowhere she would lie, so the two before prove nothing");
	}

	// --- An attack in a world that is closed and opened again ---

	private int hands;

	/** Brings her in on four villagers. Whether she came. */
	boolean comesIn() {
		// Then only a ship still known to be attacking has anybody to fire at.
		game.world.getServer().runCommand("gamerule pillager-pirates-justfatlard:ships_fire_on_players false");
		game.world.getServer().runCommand("effect give @a minecraft:resistance infinite 4 true");
		game.world.getServer().runCommand("gamemode survival @a");
		game.face(Direction.WEST);
		boolean came = tries(game.get(level -> {
			List<Villager> all = new ArrayList<>();
			for (int i = 0; i < 4; i++) all.add((Villager) stand(level, EntityTypes.VILLAGER, quay.offset(6, 0, i * 6 - 9)));
			return all;
		}));
		game.face(Direction.EAST);
		game.context.waitTicks(20);
		hands = game.get(level -> raiders(level).size());
		game.check("a sloop comes in, and her world is closed", came && hands >= 3, came ? hands + " hands" : "there was nowhere she would lie");
		return came;
	}

	void closedInHerWarning() {
		// Long enough for one lost on the way to be gone.
		game.context.waitTicks(100);
		game.check("closed in her warning, she is there with all her crew", game.get(level -> raiders(level).size() == hands && guns(level).size() == 2),
			game.get(level -> raiders(level).size() + " of " + hands + " hands, " + guns(level).size() + " guns"));
		outOfSightOfHer();
		later(1200);
		game.check("and opens fire when it is up", fires(800), "no shot in forty seconds");
	}

	/** Far enough off that her water is let go of, and near enough to count as there. */
	private void outOfSightOfHer() {
		int whole = game.get(this::loaded);
		int far = game.context.computeOnClient(client -> client.options.renderDistance().get());
		game.run(level -> player().teleportTo(quay.getX() - 80.5, quay.getY() - GunsAndRaids.DEEP, quay.getZ() + 0.5));
		game.context.runOnClient(client -> client.options.renderDistance().set(2));
		boolean gone = game.until(600, level -> loaded(level) == 0);
		game.run(level -> {
			lookedAt = 0;
			broughtBack = 0;
			letGo = this;
		});
		game.context.waitTicks(100);
		game.run(level -> letGo = null);
		game.check("nothing brings it back while nobody is by it", gone && lookedAt >= 90 && broughtBack == 0, "loaded in " + broughtBack + " of " + lookedAt + " ticks");
		game.run(level -> player().teleportTo(quay.getX() - 14.5, quay.getY(), quay.getZ() + 0.5));
		game.context.runOnClient(client -> client.options.renderDistance().set(far));
		boolean back = game.until(600, level -> loaded(level) == whole && !raiders(level).isEmpty());
		game.check("her water can be let go of and come back to", gone && back, gone ? "she never came back" : "it stayed loaded");
	}

	/** How many chunks of the water she can lie in are loaded, without asking for any. */
	private int loaded(ServerLevel level) {
		int found = 0;
		for (int x = quay.getX() + 11 >> 4; x <= quay.getX() + 57 >> 4; x++) {
			for (int z = quay.getZ() - 30 >> 4; z <= quay.getZ() + 30 >> 4; z++) if (level.getChunkSource().getChunkNow(x, z) != null) found++;
		}
		return found;
	}

	void closedAtHerGuns() {
		game.check("closed at her guns, she goes on firing", fires(800), "no shot in forty seconds");
		game.check("and one villager can die", game.get(level -> !raiders(level).isEmpty() && !struck(level, folk(level).getFirst())), "nobody can");
	}

	void closedWhenItIsOver() {
		game.check("closed after that death, her guns stay quiet", !fires(400), "she fired again");
		game.check("she is there while somebody watches", game.get(level -> guns(level).size()) == 2, "she went before their eyes");
		int left = game.get(level -> raiders(level).isEmpty() ? 0 : folk(level).size());
		game.check("and that death is still the last", left > 0 && game.get(level -> folk(level).stream().allMatch(each -> struck(level, each))), left + " were left, and another died");
		game.face(Direction.WEST);
		game.check("and gone when nobody does", game.until(200, level -> guns(level).isEmpty() && raiders(level).isEmpty()), "she is still there");
		Map<BlockPos, BlockState> odd = game.get(game::water);
		game.check("with nothing left behind", odd.isEmpty(), odd.size() + " blocks left, such as " + odd.entrySet().stream().findFirst());
	}

	private List<Villager> folk(ServerLevel level) {
		return level.getEntitiesOfClass(Villager.class, new AABB(quay).inflate(30), LivingEntity::isAlive);
	}

	/** Several goes, since where she looks for water is chance. */
	private boolean tries(List<Villager> folk) {
		return game.get(level -> {
			for (int go = 0; go < 5; go++) if (Raids.attack(level, mark(folk))) return true;
			return false;
		});
	}

	private void villages(boolean on) {
		game.world.getServer().runCommand("gamerule pillager-pirates-justfatlard:ships_attack_villages " + on);
	}

	/** The water as it was, and no pirates on it. */
	private void restore() {
		game.run(level -> {
			raiders(level).forEach(Entity::discard);
			for (BlockPos at : game.water(level).keySet()) {
				level.setBlock(at, at.getY() < quay.getY() ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(),
					Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
			}
		});
		game.context.waitTicks(30);
	}

	private static Villager mark(List<Villager> folk) {
		return folk.stream().filter(LivingEntity::isAlive).findFirst().orElseThrow();
	}

	/** One of the raiders strikes a villager a blow nobody lives through. Whether they did. */
	private boolean struck(ServerLevel level, AbstractVillager villager) {
		villager.hurtServer(level, level.damageSources().mobAttack(raiders(level).getFirst()), 1000);
		return villager.isAlive();
	}

	private void later(long ticks) {
		game.run(level -> ((ServerLevelData) level.getLevelData()).setGameTime(level.getGameTime() + ticks));
		game.context.waitTicks(25);
	}

	private ServerPlayer player() {
		return game.world.getConnection().getServerPlayer();
	}

	private List<Raider> raiders(ServerLevel level) {
		return level.getEntitiesOfClass(Raider.class, new AABB(quay).inflate(90), each -> each.isAlive() && each.entityTags().contains(RAIDER));
	}

	private List<CannonBlockEntity> guns(ServerLevel level) {
		List<CannonBlockEntity> found = new ArrayList<>();
		for (BlockPos at : BlockPos.betweenClosed(quay.offset(11, 0, -30), quay.offset(57, 5, 30))) {
			if (level.getBlockEntity(at) instanceof CannonBlockEntity gun) found.add(gun);
		}
		return found;
	}

	/** Whether a gun goes off within this long. Each shot is counted as it is fired: one can fly and land between two looks. */
	private boolean fires(int ticks) {
		game.run(level -> shots = 0);
		return game.until(ticks, level -> shots > 0);
	}

	private static Mob stand(ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		level.addFreshEntity(mob);
		return mob;
	}
}
