package justfatlard.pillager_pirates.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import justfatlard.pillager_pirates.ship.ShipType;
import justfatlard.pillager_pirates.worldgen.PirateShipPiece;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pirate ships with Block Cannon beside them, and without it. Which of the two a run was is the first
 * thing it says, so a run meant to have the guns cannot pass by not finding them.
 *
 * <p>A tank of deep water is built on flat land with a quay to the west of it, since a flat world has
 * no sea. Every check is made even when one before it fails, and each says so when it passes.
 *
 * <p>Only at the full test level ({@code -Ptest.level=full}), or the attack whose world is closed and
 * opened alone ({@code -Ptest.level=reopened}).
 */
public final class GunsAndRaids implements FabricClientGameTest {
	static final int DEEP = 5;

	ClientGameTestContext context;
	TestSingleplayerContext world;
	/** On the quay, just above the water: the villagers' end of things. A ship's berth is a block lower, the top of the water. */
	BlockPos quay;
	private final List<String> failed = new ArrayList<>();
	private int passed;

	@Override
	public void runTest(ClientGameTestContext context) {
		String asked = System.getProperty("pandorical.test.level", "smoke");
		boolean all = "full".equalsIgnoreCase(asked);
		if (!all && !"reopened".equalsIgnoreCase(asked)) return;
		boolean guns = FabricLoader.getInstance().isModLoaded("block-cannon-justfatlard");
		System.out.println("PIRATES with Block Cannon: " + guns + ", with Village Quests: " + FabricLoader.getInstance().isModLoaded("village-quests-justfatlard"));
		this.context = context;
		passed = 0;
		failed.clear();
		if (all) {
			try (TestSingleplayerContext made = context.worldBuilder().create()) {
				begin(made);
				if (guns) new Attack(this).run();
				else plain();
			}
			// Closing a world still coming out of a pause deadlocks the harness's own tick lock.
			context.waitTicks(10);
		}
		if (guns) closedAndOpened();
		System.out.println("PIRATES " + passed + " passed, " + failed.size() + " failed");
		if (passed + failed.size() < (!guns ? 2 : all ? 46 : 10)) failed.add("only " + (passed + failed.size()) + " checks ran");
		if (!failed.isEmpty()) throw new AssertionError("pirates: " + String.join("; ", failed));
	}

	private void begin(TestSingleplayerContext made) {
		world = made;
		world.getConnection().waitForChunksRender();
		world.getServer().runCommand("gamerule spawn_mobs false");
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("gamemode creative @a");
		tank();
	}

	/** One attack with its world closed three times: in the warning, while she fires, and once it is over. */
	private void closedAndOpened() {
		TestWorldSave save;
		Attack attack;
		try (TestSingleplayerContext made = context.worldBuilder().create()) {
			begin(made);
			save = made.getWorldSave();
			attack = new Attack(this);
			if (!attack.comesIn()) return;
		}
		for (Runnable part : List.<Runnable>of(attack::closedInHerWarning, attack::closedAtHerGuns, attack::closedWhenItIsOver)) {
			context.waitTicks(10);
			try (TestSingleplayerContext again = save.open()) {
				world = again;
				world.getConnection().waitForChunksRender();
				face(Direction.EAST);
				part.run();
				context.waitTicks(20);
			}
		}
		context.waitTicks(10);
	}

	/** Without Block Cannon a ship has her rails and nothing else changes. */
	private void plain() {
		BlockPos berth = quay.offset(30, -1, 0);
		run(level -> PirateShipPiece.launch(level, ShipType.SLOOP, berth, Rotation.NONE, 7));
		context.waitTicks(20);
		check("a ship without Block Cannon stands whole", get(level -> {
			BlockPos rail = PirateShipPiece.toWorld(berth, Rotation.NONE, ShipType.SLOOP, new BlockPos(3, ShipType.SLOOP.deck + 1, 9));
			return !level.getBlockState(rail).isAir();
		}), "there is a gap in the rail where a gun would go");
		check("and goes without a trace", get(level -> {
			Map<BlockPos, BlockState> before = water(level);
			PirateShipPiece.clearAway(level, ShipType.SLOOP, berth, Rotation.NONE, 7);
			return before.size() > water(level).size();
		}) && get(level -> water(level).isEmpty()), "something of her is left");
	}

	// --- Shared with the attack ---

	/** Water five deep over a floor, forty-four by sixty, and a stone quay along its west side. */
	private void tank() {
		run(level -> {
			ServerPlayer player = world.getConnection().getServerPlayer();
			BlockPos ground = player.blockPosition();
			quay = ground.offset(0, DEEP, 0);
			for (BlockPos at : BlockPos.betweenClosed(ground.offset(-24, 0, -31), ground.offset(58, DEEP, 31))) {
				int x = at.getX() - ground.getX();
				int z = Math.abs(at.getZ() - ground.getZ());
				int y = at.getY() - ground.getY();
				boolean wall = x <= 10 || x == 58 || z == 31 || y == 0;
				if (wall && y < DEEP || x <= 10 && x >= 8 && y < DEEP) level.setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				else if (y < DEEP) level.setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			player.teleportTo(quay.getX() - 14.5, quay.getY(), quay.getZ() + 0.5);
		});
		context.waitTicks(10);
	}

	/** Whatever in and over the tank is not the water and air it was made with. */
	Map<BlockPos, BlockState> water(ServerLevel level) {
		Map<BlockPos, BlockState> odd = new HashMap<>();
		for (BlockPos at : BlockPos.betweenClosed(quay.offset(11, 1 - DEEP, -30), quay.offset(57, 24, 30))) {
			BlockState state = level.getBlockState(at);
			boolean fine = at.getY() < quay.getY() ? state.is(Blocks.WATER) && state.getFluidState().isSource() : state.isAir();
			if (!fine) odd.put(at.immutable(), state);
		}
		return odd;
	}

	void check(String name, boolean held, String otherwise) {
		System.out.println((held ? "PASS pirates: " : "FAIL pirates: ") + name + (held ? "" : " (" + otherwise + ")"));
		if (held) passed++;
		else failed.add(name + " (" + otherwise + ")");
	}

	@FunctionalInterface
	interface OnLevel {
		void run(ServerLevel level);
	}

	void run(OnLevel what) {
		world.getServer().runOnServer(server -> what.run(server.overworld()));
	}

	<T> T get(Function<ServerLevel, T> what) {
		return world.getServer().computeOnServer(server -> what.apply(server.overworld()));
	}

	/** Waits until this holds, twenty ticks at a time. Whether it came to. */
	boolean until(int ticks, Function<ServerLevel, Boolean> what) {
		for (int waited = 0; waited < ticks; waited += 20) {
			if (get(what)) return true;
			context.waitTicks(20);
		}
		return get(what);
	}

	/** Turns the player to face this way, on the client, which is where their look comes from. */
	void face(Direction way) {
		context.runOnClient(client -> {
			client.player.setYRot(way.toYRot());
			client.player.setXRot(0);
		});
		context.waitTicks(4);
	}
}
