package justfatlard.pillager_pirates.integration;

import java.util.List;
import justfatlard.block_cannon.Land;
import justfatlard.pillager_pirates.PillagerPirates;
import justfatlard.pillager_pirates.PirateRules;
import justfatlard.pillager_pirates.integration.RaidLog.Phase;
import justfatlard.pillager_pirates.integration.RaidLog.Raid;
import justfatlard.pillager_pirates.ship.Blueprint;
import justfatlard.pillager_pirates.ship.Crew;
import justfatlard.pillager_pirates.ship.ShipType;
import justfatlard.pillager_pirates.ship.Shipwright;
import justfatlard.pillager_pirates.worldgen.PirateShipPiece;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A pirate sloop that comes in to attack a village by the water, or a villager tradeship.
 *
 * <p>She arrives where nobody is looking and lies a minute with her guns quiet, then fires until one
 * villager is dead, or until she gives up. That one death ends it: the pirates have what they came for.
 * She is gone once nobody is watching her, unless somebody has beaten her crew, when she is theirs.
 *
 * <p>Only reached behind an {@code isModLoaded} check for Block Cannon, as {@link ShipGuns} is.
 */
public final class Raids {
	private Raids() {}

	/** Given besides {@link Crew#TAG} to the crew of a ship that came to attack. */
	private static final String RAIDER = PillagerPirates.MOD_ID + ".raider";
	/** A villager a player has used a name tag on: with Village Quests about, every villager has a name. */
	private static final String NAMED = PillagerPirates.MOD_ID + ".named";
	private static final String TRADESHIP_CREW = "villager-tradeships-justfatlard.crew";
	private static final String TRADESHIP_CAPTAIN = "villager-tradeships-justfatlard.captain";

	private static final int DAY = 24000;
	/** No sooner than this into a world, and no sooner than this to one place again. */
	private static final int GRACE = 3 * DAY;
	private static final int BETWEEN = 10 * DAY;
	/** Visits this near one another are to one place. */
	private static final double ONE_PLACE = 160;
	/** How often a village somebody is at may be picked, and one time in how many it is. */
	private static final int LOOK_EVERY = 600;
	private static final int ONE_IN = 30;
	private static final int WARNING = 1200;
	/** She gives up after this long at her guns. */
	private static final int PATIENCE = 6000;
	private static final double AT_THE_VILLAGE = 64;
	/** With no player this near, there is nobody to see it and so no attack. */
	private static final double WITNESS = 128;

	private static final ShipType SHIP = ShipType.SLOOP;
	private static final int NEAREST = 24;
	private static final int FARTHEST = 34;
	private static final int TRIES = 48;

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % 20 != 0 || level.players().isEmpty()) return;
			RaidLog log = RaidLog.of(level);
			for (Raid raid : log.raids()) step(level, log, raid);
			if (level.getGameTime() % LOOK_EVERY == 0) look(level, log);
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((victim, source, amount) -> {
			if (!(victim instanceof AbstractVillager villager) || !(villager.level() instanceof ServerLevel level) || !raider(source)) return true;
			Raid raid = firing(level, villager);
			if (raid != null && !spared(level, villager)) return true;
			villager.setHealth(1);
			return false;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (!(victim instanceof AbstractVillager) || !(victim.level() instanceof ServerLevel level) || !raider(source)) return;
			Raid raid = firing(level, victim);
			if (raid == null) return;
			RaidLog.of(level).turn(raid, Phase.LEAVING, level.getGameTime());
			horn(level, raid, 1.2F);
			for (Raider hand : crew(level, raid)) hand.playSound(hand.getCelebrateSound(), 2, 1);
			tell(level, raid, "called_off", "The pirates have struck, and call it off");
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (entity instanceof AbstractVillager && !level.isClientSide() && player.getItemInHand(hand).is(Items.NAME_TAG)
				&& player.getItemInHand(hand).getCustomName() != null) entity.addTag(NAMED);
			return InteractionResult.PASS;
		});
	}

	// --- What the guns ask ---

	/** The attack this block of a ship belongs to. Null aboard a ship that only lies at her moorings. */
	static @Nullable Raid at(ServerLevel level, BlockPos pos) {
		for (Raid raid : RaidLog.of(level).raids()) {
			if (raid.berth.closerThan(pos, SHIP.length)) return raid;
		}
		return null;
	}

	// --- Who may die ---

	private static boolean raider(DamageSource source) {
		return source.getEntity() instanceof Raider by && by.entityTags().contains(RAIDER);
	}

	private static @Nullable Raid firing(ServerLevel level, Entity near) {
		for (Raid raid : RaidLog.of(level).raids()) {
			if (raid.phase == Phase.FIRING && raid.berth.closerThan(near.blockPosition(), WITNESS)) return raid;
		}
		return null;
	}

	/** Villagers and traders somebody would miss for more than their trades. A shot leaves them half a heart. */
	static boolean spared(ServerLevel level, AbstractVillager villager) {
		if (villager.isBaby() || villager.entityTags().contains(NAMED) || villager.entityTags().contains(TRADESHIP_CAPTAIN)) return true;
		// A trade another mod gave them, the Mail Person's or the builder's: the village has only the one.
		if (villager instanceof Villager worker && worker.getVillagerData().profession().unwrapKey().map(key -> !key.identifier().getNamespace().equals("minecraft")).orElse(false)) return true;
		if (!FabricLoader.getInstance().isModLoaded("village-quests-justfatlard")) return villager.hasCustomName();
		return QuestWork.involves(level, villager);
	}

	// --- One attack ---

	/** Once a second. */
	private static void step(ServerLevel level, RaidLog log, Raid raid) {
		long now = level.getGameTime();
		boolean here = here(level, raid);
		// An empty deck is a beaten one only where its crew would be there to count.
		if (here && (crew(level, raid).isEmpty() || taken(level, raid))) {
			log.close(raid);
			return;
		}
		if (raid.phase == Phase.LEAVING) {
			if (!here || watched(level, raid.berth)) return;
			crew(level, raid).forEach(Entity::discard);
			PirateShipPiece.clearAway(level, SHIP, raid.berth, raid.heading, raid.seed);
			log.close(raid);
			return;
		}
		boolean off = !level.getGameRules().get(PirateRules.ATTACK_VILLAGES) || level.getDifficulty() == Difficulty.PEACEFUL;
		// Her water not being loaded is no reason: it is still to come for a moment whenever a world is opened.
		if (off || witnesses(level, raid.place, WITNESS).isEmpty() || raid.phase == Phase.FIRING && now - raid.since > PATIENCE) {
			log.turn(raid, Phase.LEAVING, now);
		} else if (raid.phase == Phase.COMING && now - raid.since >= WARNING) {
			log.turn(raid, Phase.FIRING, now);
			horn(level, raid, 1);
			for (Villager villager : villagers(level, raid.place)) villager.getBrain().setMemory(MemoryModuleType.HEARD_BELL_TIME, now);
		}
	}

	/** Whether her water and everybody aboard are loaded, so that what is missing is truly gone. */
	private static boolean here(ServerLevel level, Raid raid) {
		if (!Land.ready(level, Vec3.atCenterOf(raid.berth), SHIP.length)) return false;
		int reach = SHIP.length;
		for (int x = raid.berth.getX() - reach >> 4; x <= raid.berth.getX() + reach >> 4; x++) {
			for (int z = raid.berth.getZ() - reach >> 4; z <= raid.berth.getZ() + reach >> 4; z++) {
				if (!level.areEntitiesLoaded(ChunkPos.pack(x, z))) return false;
			}
		}
		return true;
	}

	private static boolean taken(ServerLevel level, Raid raid) {
		if (!FabricLoader.getInstance().isModLoaded("big-boats-justfatlard")) return false;
		BlockPos keel = PirateShipPiece.toWorld(raid.berth, raid.heading, SHIP, new BlockPos(0, SHIP.keelY(), SHIP.length / 2));
		return BigBoatsHelm.christened(level, keel);
	}

	private static List<Raider> crew(ServerLevel level, Raid raid) {
		return level.getEntitiesOfClass(Raider.class, new AABB(raid.berth).inflate(48), each -> each.isAlive() && each.entityTags().contains(RAIDER));
	}

	private static List<Villager> villagers(ServerLevel level, BlockPos near) {
		return level.getEntitiesOfClass(Villager.class, new AABB(near).inflate(AT_THE_VILLAGE), LivingEntity::isAlive);
	}

	private static List<ServerPlayer> witnesses(ServerLevel level, BlockPos near, double within) {
		return level.getPlayers(each -> each.isAlive() && !each.isSpectator() && !each.isCreative() && each.blockPosition().closerThan(near, within));
	}

	/** Whether anybody would see a ship come or go here. */
	private static boolean watched(ServerLevel level, BlockPos berth) {
		Vec3 there = Vec3.atCenterOf(berth);
		for (ServerPlayer player : level.players()) {
			Vec3 to = there.subtract(player.getEyePosition());
			double far = to.length();
			if (far < 32) return true;
			// Wide of the edge of anybody's screen, and past where a ship is drawn.
			if (far < 192 && to.scale(1 / far).dot(player.getViewVector(1)) > 0.3) return true;
		}
		return false;
	}

	private static void horn(ServerLevel level, Raid raid, float pitch) {
		level.playSound(null, raid.berth, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 32, pitch);
	}

	private static void tell(ServerLevel level, Raid raid, String key, String english) {
		Component said = Component.translatableWithFallback("pillager-pirates.raid." + key, english);
		for (ServerPlayer player : witnesses(level, raid.place, WITNESS)) player.sendOverlayMessage(said);
	}

	// --- Where she comes in ---

	/** Now and then, a village or a tradeship somebody is at. */
	private static void look(ServerLevel level, RaidLog log) {
		if (level.getGameTime() < GRACE || level.getRandom().nextInt(ONE_IN) != 0) return;
		List<ServerPlayer> players = level.getPlayers(each -> each.isAlive() && !each.isSpectator() && !each.isCreative());
		if (players.isEmpty()) return;
		ServerPlayer player = players.get(level.getRandom().nextInt(players.size()));
		List<Villager> about = villagers(level, player.blockPosition()).stream()
			.filter(each -> each.entityTags().contains(TRADESHIP_CREW) || level.isVillage(each.blockPosition())).toList();
		if (about.size() < 3) return;
		attack(level, about.get(level.getRandom().nextInt(about.size())));
	}

	/** Brings a sloop in on whoever lives round this villager, if she may come and has water to lie in. */
	public static boolean attack(ServerLevel level, Villager mark) {
		RaidLog log = RaidLog.of(level);
		long now = level.getGameTime();
		if (!level.getGameRules().get(PirateRules.ATTACK_VILLAGES) || level.getDifficulty() == Difficulty.PEACEFUL) return false;
		if (log.underWay() || log.visited(mark.blockPosition(), ONE_PLACE, now - BETWEEN)) return false;

		RandomSource random = level.getRandom();
		long seed = random.nextLong();
		Blueprint plan = Shipwright.draw(SHIP, seed);
		for (int i = 0; i < TRIES; i++) {
			double way = random.nextDouble() * Math.PI * 2;
			double far = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
			BlockPos berth = surface(level, mark.getX() + Math.cos(way) * far, mark.getZ() + Math.sin(way) * far);
			if (berth == null) continue;
			// Broadside on, which is where her guns are.
			boolean alongX = Math.abs(mark.getZ() - berth.getZ()) > Math.abs(mark.getX() - berth.getX());
			Rotation heading = alongX ? random.nextBoolean() ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90
				: random.nextBoolean() ? Rotation.NONE : Rotation.CLOCKWISE_180;
			if (!lies(level, plan, berth, heading) || watched(level, berth) || !overlooks(level, berth, mark)) continue;

			Raid raid = new Raid(berth, heading, seed, mark.blockPosition(), Phase.COMING, now);
			BoundingBox box = PirateShipPiece.launch(level, SHIP, berth, heading, seed);
			for (Raider hand : level.getEntitiesOfClass(Raider.class, AABB.of(box).inflate(2), each -> each.entityTags().contains(Crew.TAG))) hand.addTag(RAIDER);
			log.begin(raid);
			horn(level, raid, 0.8F);
			tell(level, raid, "coming", "A pirate ship has come in");
			return true;
		}
		return false;
	}

	/** The top of whatever lies there, water or not. Null where the land is not made yet. */
	private static @Nullable BlockPos surface(ServerLevel level, double x, double z) {
		if (!Land.ready(level, new Vec3(x, 0, z), SHIP.length + 2)) return null;
		return level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, BlockPos.containing(x, 0, z)).below();
	}

	/** Whether she would float there: deep water under all of her, and nothing where she would stand. */
	private static boolean lies(ServerLevel level, Blueprint plan, BlockPos berth, Rotation heading) {
		if (!water(level, berth)) return false;
		int beam = SHIP.halfBeam + 1;
		for (int z = -2; z <= SHIP.length + 1; z++) {
			for (int x = -beam; x <= beam; x++) {
				for (int y = 0; y >= -SHIP.draft - 1; y--) {
					if (!water(level, PirateShipPiece.toWorld(berth, heading, SHIP, new BlockPos(x, y, z)))) return false;
				}
			}
		}
		for (BlockPos local : plan.blocks().keySet()) {
			if (local.getY() > 0 && !level.getBlockState(PirateShipPiece.toWorld(berth, heading, SHIP, local)).isAir()) return false;
		}
		return level.getEntitiesOfClass(Entity.class, new AABB(berth).inflate(SHIP.length), each -> !(each instanceof ServerPlayer) && each.isPickable() && !(each instanceof LivingEntity)).isEmpty();
	}

	private static boolean water(ServerLevel level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** Whether a gun on her deck would have somebody there in its sights. */
	private static boolean overlooks(ServerLevel level, BlockPos berth, Villager mark) {
		Vec3 deck = Vec3.atCenterOf(berth.above(SHIP.deck + 2));
		if (Math.abs(mark.getY() - deck.y) > 16) return false;
		for (Villager each : level.getEntitiesOfClass(Villager.class, mark.getBoundingBox().inflate(24), LivingEntity::isAlive)) {
			if (Land.ready(level, deck, each.position(), 1) && level.clip(new ClipContext(deck, each.getEyePosition(),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, each)).getType() == HitResult.Type.MISS) return true;
		}
		return false;
	}
}
