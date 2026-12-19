package com.pokemon.battle;

import com.pokemon.api.IMove;
import java.util.Objects;
import java.util.Random;

/**
 * Pure per-round turn-order resolver.
 * Orders combatants by:
 *   1. Higher {@link IMove#priority()} first
 *   2. Higher {@link Battler#getEffectiveSpeed()} first
 *   3. Exact speed ties broken via {@link Random#nextBoolean()}
 */
public final class TurnOrder
{
    public record RoundPlan(Battler first, IMove firstMove, Battler second, IMove secondMove)
    {
        public Battle createBattle(Random random)
        {
            return new Battle(first, second, random);
        }
    }

    private TurnOrder()
    {
    }

    public static RoundPlan resolve(Battler a, IMove moveA, Battler b, IMove moveB, Random random)
    {
        return resolve(a, moveA, b, moveB, random, Weather.NONE);
    }

    public static RoundPlan resolve(Battler a, IMove moveA, Battler b, IMove moveB, Random random, Weather weather)
    {
        Objects.requireNonNull(a, "a must not be null");
        Objects.requireNonNull(moveA, "moveA must not be null");
        Objects.requireNonNull(b, "b must not be null");
        Objects.requireNonNull(moveB, "moveB must not be null");
        Objects.requireNonNull(random, "random must not be null");

        return firstActsBeforeSecond(a, moveA, b, moveB, random, weather)
            ? new RoundPlan(a, moveA, b, moveB)
            : new RoundPlan(b, moveB, a, moveA);
    }

    public static boolean firstActsBeforeSecond(Battler a, IMove moveA, Battler b, IMove moveB, Random random)
    {
        return firstActsBeforeSecond(a, moveA, b, moveB, random, Weather.NONE);
    }

    private static int effectivePriority(Battler holder, Battler opponent, IMove move, Weather weather)
    {
        int basePriority = move.priority();
        String slug = com.pokemon.data.MoveFlags.toSlug(extractName(move));
        Element element = extractElement(move);
        com.pokemon.effects.MoveCategory cat = extractCategoryHint(move);
        com.pokemon.abilities.MoveContext mCtx = new com.pokemon.abilities.MoveContext(
            slug, element, cat, 0.0, com.pokemon.data.MoveFlags.forSlug(slug));
        Battle view = new Battle(holder, opponent, new Random(0L));
        view.setWeather(weather);
        return holder.getAbility().modifyPriority(
            new com.pokemon.abilities.AbilityContext(view, holder, opponent), mCtx, basePriority);
    }

    private static boolean actsLast(Battler holder, Battler opponent, IMove move, Weather weather)
    {
        String slug = com.pokemon.data.MoveFlags.toSlug(extractName(move));
        Element element = extractElement(move);
        com.pokemon.effects.MoveCategory cat = extractCategoryHint(move);
        com.pokemon.abilities.MoveContext mCtx = new com.pokemon.abilities.MoveContext(
            slug, element, cat, 0.0, com.pokemon.data.MoveFlags.forSlug(slug));
        Battle view = new Battle(holder, opponent, new Random(0L));
        view.setWeather(weather);
        return holder.getAbility().actsLastInBracket(
            new com.pokemon.abilities.AbilityContext(view, holder, opponent), mCtx);
    }

    private static String extractName(IMove move)
    {
        if (move instanceof com.pokemon.moves.Move m) { return m.getName(); }
        if (move instanceof com.pokemon.moves.WithPrecondition p) { return extractName(p.getWrapped()); }
        if (move instanceof com.pokemon.moves.WithApplicability a) { return extractName(a.getWrapped()); }
        return "";
    }

    private static Element extractElement(IMove move)
    {
        if (move instanceof com.pokemon.moves.Move m) { return m.getElement(); }
        if (move instanceof com.pokemon.moves.WithPrecondition p) { return extractElement(p.getWrapped()); }
        if (move instanceof com.pokemon.moves.WithApplicability a) { return extractElement(a.getWrapped()); }
        return Element.NORMAL;
    }

    private static com.pokemon.effects.MoveCategory extractCategoryHint(IMove move)
    {
        String slug = com.pokemon.data.MoveFlags.toSlug(extractName(move));
        return com.pokemon.data.MoveFlags.isStatusMoveSlug(slug)
            ? com.pokemon.effects.MoveCategory.STATUS
            : com.pokemon.effects.MoveCategory.PHYSICAL;
    }

    private static boolean firstActsBeforeSecond(Battler a, IMove moveA, Battler b, IMove moveB, Random random, Weather weather)
    {
        int prioA = effectivePriority(a, b, moveA, weather);
        int prioB = effectivePriority(b, a, moveB, weather);
        int priorityComparison = Integer.compare(prioA, prioB);
        if (priorityComparison != 0)
        {
            return priorityComparison > 0;
        }

        boolean aLast = actsLast(a, b, moveA, weather);
        boolean bLast = actsLast(b, a, moveB, weather);
        if (aLast != bLast)
        {
            return !aLast;
        }

        int speedComparison = Integer.compare(a.getEffectiveSpeed(weather), b.getEffectiveSpeed(weather));
        if (speedComparison != 0)
        {
            return speedComparison > 0;
        }

        return random.nextBoolean();
    }
}
