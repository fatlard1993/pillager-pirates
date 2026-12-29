package justfatlard.pillager_pirates.integration;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import justfatlard.pillager_pirates.PillagerPirates;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** The attack under way in a world, any sloop that has yet to slip away from the last, and where they have been. */
final class RaidLog extends SavedData {
	enum Phase implements StringRepresentable {
		/** Lying offshore, guns quiet: the warning. */
		COMING,
		FIRING,
		/** Done, one way or the other, and gone as soon as nobody is watching. */
		LEAVING;

		private static final Codec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);

		@Override
		public String getSerializedName() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** One sloop: where she lies, what she was drawn from, and who she came for. */
	static final class Raid {
		private static final Codec<Raid> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.fieldOf("berth").forGetter(raid -> raid.berth),
			Codec.INT.fieldOf("heading").forGetter(raid -> raid.heading.ordinal()),
			Codec.LONG.fieldOf("seed").forGetter(raid -> raid.seed),
			BlockPos.CODEC.fieldOf("place").forGetter(raid -> raid.place),
			Phase.CODEC.fieldOf("phase").forGetter(raid -> raid.phase),
			Codec.LONG.fieldOf("since").forGetter(raid -> raid.since)
		).apply(instance, (berth, heading, seed, place, phase, since) ->
			new Raid(berth, Rotation.values()[Math.floorMod(heading, 4)], seed, place, phase, since)));

		final BlockPos berth;
		final Rotation heading;
		final long seed;
		final BlockPos place;
		Phase phase;
		long since;

		Raid(BlockPos berth, Rotation heading, long seed, BlockPos place, Phase phase, long since) {
			this.berth = berth;
			this.heading = heading;
			this.seed = seed;
			this.place = place;
			this.phase = phase;
			this.since = since;
		}
	}

	private record Visit(BlockPos place, long at) {
		private static final Codec<Visit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.fieldOf("place").forGetter(Visit::place),
			Codec.LONG.fieldOf("at").forGetter(Visit::at)
		).apply(instance, Visit::new));
	}

	private static final Codec<RaidLog> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Raid.CODEC.listOf().fieldOf("raids").forGetter(log -> log.raids),
		Visit.CODEC.listOf().fieldOf("visits").forGetter(log -> log.visits)
	).apply(instance, RaidLog::new));

	private static final SavedDataType<RaidLog> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(PillagerPirates.MOD_ID, "raids"), RaidLog::new, CODEC, DataFixTypes.LEVEL);

	private final List<Raid> raids;
	private final List<Visit> visits;

	private RaidLog() {
		this(List.of(), List.of());
	}

	private RaidLog(List<Raid> raids, List<Visit> visits) {
		this.raids = new ArrayList<>(raids);
		this.visits = new ArrayList<>(visits);
	}

	static RaidLog of(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	/** A copy, so one may be struck off while they are gone through. */
	List<Raid> raids() {
		return List.copyOf(raids);
	}

	boolean underWay() {
		return raids.stream().anyMatch(raid -> raid.phase != Phase.LEAVING);
	}

	void begin(Raid raid) {
		raids.add(raid);
		visits.add(new Visit(raid.place, raid.since));
		setDirty();
	}

	void turn(Raid raid, Phase phase, long now) {
		raid.phase = phase;
		raid.since = now;
		setDirty();
	}

	void close(Raid raid) {
		raids.remove(raid);
		setDirty();
	}

	/** Whether anywhere this near was attacked since then. Older visits are forgotten. */
	boolean visited(BlockPos near, double within, long since) {
		if (visits.removeIf(visit -> visit.at < since)) setDirty();
		return visits.stream().anyMatch(visit -> visit.place.closerThan(near, within));
	}
}
