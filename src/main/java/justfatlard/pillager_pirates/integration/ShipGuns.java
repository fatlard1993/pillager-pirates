package justfatlard.pillager_pirates.integration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import justfatlard.block_cannon.Ballistics;
import justfatlard.block_cannon.BlockCannon;
import justfatlard.block_cannon.CannonBlock;
import justfatlard.block_cannon.CannonBlockEntity;
import justfatlard.block_cannon.Land;
import justfatlard.pillager_pirates.PirateRules;
import justfatlard.pillager_pirates.ship.Crew;
import justfatlard.pillager_pirates.worldgen.PirateShipPiece;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Guns in a pirate ship's rail and the pillagers who fire them, when Block Cannon is installed.
 *
 * <p>Whoever comes near is warned first: a horn, and the barrel swinging round. Stone and gravel only,
 * and a mob's shot places nothing, so no gun of theirs changes a block of their ship or anybody's.
 *
 * <p>Only reached behind an {@code isModLoaded} check, as {@link BigBoatsHelm} is.
 */
public final class ShipGuns {
	private ShipGuns() {}

	/** How near a player may come before they are fired on. */
	private static final double REACH = 32;
	/** How far one that came to attack fires, which is from her berth to the houses. */
	private static final double RAID_REACH = 48;
	/** Nothing is looked at with no player this near to see it. */
	private static final double AWAKE = 64;
	/** From the horn to the first shot, and from one shot to the next, for the whole ship. */
	private static final int WARNING = 60;
	private static final int BETWEEN = 120;
	/** Long enough out of sight, and they stand down. */
	private static final int LOST = 60;
	private static final int CHARGE = 4;
	/** Nearer than this a gun is loaded with gravel. */
	private static final double POINT_BLANK = 9;
	private static final double AT_THE_GUN = 4;
	private static final double SAME_SHIP = 40;

	private static final Set<Pillager> CREW = new HashSet<>();
	private static final Map<CannonBlockEntity, Duty> DUTIES = new HashMap<>();

	/** One pillager at one gun, and who it is trained on. */
	private static final class Duty {
		private final Pillager gunner;
		private LivingEntity mark;
		private int wait = WARNING;
		private int unseen;
		private double miss;

		private Duty(Pillager gunner, LivingEntity mark) {
			this.gunner = gunner;
			this.mark = mark;
		}
	}

	/** Stands a gun in the rail, packed and loaded, with rail over it. */
	public static void place(WorldGenLevel level, BlockPos pos, Direction out, BlockState rail) {
		level.setBlock(pos, BlockCannon.cannon("spruce").defaultBlockState().setValue(CannonBlock.FACING, out), Block.UPDATE_CLIENTS);
		level.setBlock(pos.above(), rail, Block.UPDATE_CLIENTS);
		PirateShipPiece.joinLater(level, pos.above());
		if (level.getBlockEntity(pos) instanceof CannonBlockEntity cannon) pack(cannon, Items.STONE);
	}

	private static void pack(CannonBlockEntity cannon, net.minecraft.world.item.Item load) {
		cannon.setItem(0, new ItemStack(Items.GUNPOWDER, CHARGE));
		cannon.setItem(1, new ItemStack(load));
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Pillager pillager && Crew.isCrew(pillager, level)) CREW.add(pillager);
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Pillager pillager) CREW.remove(pillager);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CREW.clear();
			DUTIES.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (CREW.isEmpty()) return;
			if (server.getTickCount() % 20 == 0) CREW.forEach(ShipGuns::lookOut);
			DUTIES.entrySet().removeIf(duty -> !serve(duty.getKey(), duty.getValue()));
		});
	}

	/** Sends an idle hand to a gun near them that has somebody in its sights. */
	private static void lookOut(Pillager hand) {
		if (!hand.isAlive() || !(hand.level() instanceof ServerLevel level) || level.getDifficulty() == Difficulty.PEACEFUL) return;
		if (!level.hasNearbyAlivePlayer(hand.getX(), hand.getY(), hand.getZ(), Raids.at(level, hand.blockPosition()) == null ? AWAKE : 2 * AWAKE)) return;
		if (DUTIES.values().stream().anyMatch(duty -> duty.gunner == hand)) return;
		if (!Land.ready(level, hand.position(), 8)) return;
		BlockPos feet = hand.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-7, -1, -7), feet.offset(7, 1, 7))) {
			if (!(level.getBlockState(pos).getBlock() instanceof CannonBlock)) continue;
			if (!(level.getBlockEntity(pos) instanceof CannonBlockEntity gun) || gun.held() || DUTIES.containsKey(gun)) continue;
			LivingEntity mark = mark(level, gun);
			if (mark == null || christened(level, gun.getBlockPos())) continue;
			// One that came to attack has blown hers already.
			if (shipmates(gun) == 0 && Raids.at(level, pos) == null) {
				Vec3 at = gun.pivot();
				level.playSound(null, at.x, at.y, at.z, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 24, 1);
			}
			DUTIES.put(gun, new Duty(hand, mark));
			return;
		}
	}

	private static boolean christened(ServerLevel level, BlockPos pos) {
		return FabricLoader.getInstance().isModLoaded("big-boats-justfatlard") && BigBoatsHelm.christened(level, pos);
	}

	/** How many other guns of the same ship are being served. */
	private static int shipmates(CannonBlockEntity gun) {
		return (int) DUTIES.keySet().stream()
			.filter(other -> other != gun && other.getLevel() == gun.getLevel() && other.getBlockPos().closerThan(gun.getBlockPos(), SAME_SHIP)).count();
	}

	/** One tick at a gun. Whether to stay at it. */
	private static boolean serve(CannonBlockEntity gun, Duty duty) {
		Pillager gunner = duty.gunner;
		if (gun.isRemoved() || gun.held() || !gunner.isAlive() || gunner.isRemoved() || !(gun.getLevel() instanceof ServerLevel level)
			|| gunner.level() != level || level.getDifficulty() == Difficulty.PEACEFUL) return false;
		if (level.getGameTime() % 10 == 0) {
			if (sees(level, gun, duty.mark)) {
				duty.unseen = 0;
			} else {
				LivingEntity other = mark(level, gun);
				if (other != null) duty.mark = other;
				else if ((duty.unseen += 10) >= LOST) return false;
			}
			if (christened(level, gun.getBlockPos())) return false;
		}
		Vec3 at = gun.pivot();
		if (gunner.position().distanceToSqr(at) > 2.5 * 2.5) gunner.getNavigation().moveTo(at.x, at.y, at.z, 1);
		gunner.getLookControl().setLookAt(duty.mark);
		Vec3 aim = aim(gun, duty.mark);
		boolean trained = aim != null && gun.swing((float) (aim.x + duty.miss), (float) aim.y);
		if (duty.wait > 0) duty.wait--;
		if (duty.wait > 0 || !trained || duty.unseen > 0 || gunner.position().distanceToSqr(at) > AT_THE_GUN * AT_THE_GUN) return true;
		pack(gun, duty.mark.position().closerThan(at, POINT_BLANK) ? Items.GRAVEL : Items.STONE);
		if (gun.light(gunner)) {
			duty.wait = BETWEEN * (1 + shipmates(gun));
			duty.miss = (level.getRandom().nextDouble() - 0.5) * 8;
			LivingEntity next = mark(level, gun);
			if (next != null) duty.mark = next;
		}
		return true;
	}

	/**
	 * Who this gun fires on next. At her moorings a ship fires on the nearest player and nobody else; one
	 * that came to attack fires, once her warning is up, on anybody of the place, as they come.
	 */
	private static @Nullable LivingEntity mark(ServerLevel level, CannonBlockEntity gun) {
		Vec3 at = gun.pivot();
		RaidLog.Raid raid = Raids.at(level, gun.getBlockPos());
		if (raid == null) {
			if (!level.getGameRules().get(PirateRules.FIRE_ON_PLAYERS)) return null;
			LivingEntity best = null;
			for (Player each : level.players()) {
				if ((best == null || each.distanceToSqr(at) < best.distanceToSqr(at)) && sees(level, gun, each)) best = each;
			}
			return best;
		}
		if (raid.phase != RaidLog.Phase.FIRING) return null;
		List<LivingEntity> seen = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(gun.getBlockPos()).inflate(RAID_REACH),
			each -> (each instanceof Player || each instanceof IronGolem || each instanceof Villager villager && !villager.isBaby()) && sees(level, gun, each)));
		return seen.isEmpty() ? null : seen.get(level.getRandom().nextInt(seen.size()));
	}

	private static boolean sees(ServerLevel level, CannonBlockEntity gun, LivingEntity who) {
		if (!who.isAlive() || who.level() != level || who instanceof Player player && (player.isCreative() || player.isSpectator())) return false;
		RaidLog.Raid raid = Raids.at(level, gun.getBlockPos());
		if (raid != null && raid.phase != RaidLog.Phase.FIRING) return false;
		if (!who.position().closerThan(gun.pivot(), raid == null ? REACH : RAID_REACH) || aim(gun, who) == null) return false;
		Vec3 over = gun.pivot().add(gun.getBlockState().getValue(CannonBlock.FACING).getUnitVec3());
		// A line of sight over land still being made would hold the server until it is.
		if (!Land.ready(level, gun.pivot(), who.position(), 1)) return false;
		return level.clip(new ClipContext(over, who.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
	}

	/**
	 * The yaw and pitch, as x and y, that put a shot on somebody. Null where the gun would have to fire
	 * back over its own deck, or up into the rail above it.
	 */
	private static @Nullable Vec3 aim(CannonBlockEntity gun, LivingEntity who) {
		Vec3 to = who.getBoundingBox().getCenter().subtract(gun.pivot());
		double across = Math.sqrt(to.x * to.x + to.z * to.z);
		double yaw = Math.toDegrees(Math.atan2(-to.x, to.z));
		float off = Ballistics.wrap((float) yaw - gun.getBlockState().getValue(CannonBlock.FACING).toYRot());
		double pitch = Ballistics.aim(Ballistics.speed(CHARGE), across, to.y);
		if (Math.abs(off) > 65 || Double.isNaN(pitch) || pitch < -18 || pitch > 50) return null;
		return new Vec3(yaw, pitch, 0);
	}
}
