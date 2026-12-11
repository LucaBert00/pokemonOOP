package com.pokemon.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.pokemon.battle.Element;
import com.pokemon.effects.MoveCategory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure normalization routines converting raw PokéAPI v2 JSON payloads into
 * the locked ADR-0002 catalog records ({@link AbilityEntry}, {@link MoveEntry},
 * {@link PokemonEntry}).
 */
public final class PokeApiNormalizer
{
    public record CuratedPokemonOverride(String abilitySlug, List<String> moves)
    {
    }

    private PokeApiNormalizer()
    {
    }

    public static Optional<AbilityEntry> normalizeAbility(JsonObject raw)
    {
        int id = raw.get("id").getAsInt();
        if (id > PokeApiClient.MAX_MAIN_SERIES_ID)
        {
            return Optional.empty();
        }
        if (raw.has("is_main_series") && !raw.get("is_main_series").isJsonNull()
            && !raw.get("is_main_series").getAsBoolean())
        {
            return Optional.empty();
        }

        String slug = raw.get("name").getAsString().trim().toLowerCase(Locale.ROOT);
        String displayName = extractEnglishName(raw.getAsJsonArray("names"), slug);
        String shortEffect = extractAbilityShortEffect(raw);
        return Optional.of(new AbilityEntry(id, slug, displayName, shortEffect));
    }

    public static Optional<MoveEntry> normalizeMove(JsonObject raw)
    {
        int id = raw.get("id").getAsInt();
        if (id > PokeApiClient.MAX_MAIN_SERIES_ID)
        {
            return Optional.empty();
        }

        String rawType = raw.getAsJsonObject("type").get("name").getAsString().trim().toUpperCase(Locale.ROOT);
        Element element;
        try
        {
            element = Element.valueOf(rawType);
        }
        catch (IllegalArgumentException ex)
        {
            // Skip non-battle types such as "shadow", "stellar", or "unknown"
            return Optional.empty();
        }

        String slug = raw.get("name").getAsString().trim().toLowerCase(Locale.ROOT);
        String displayName = extractEnglishName(raw.getAsJsonArray("names"), slug);

        String rawDamageClass = raw.getAsJsonObject("damage_class").get("name").getAsString().trim().toUpperCase(Locale.ROOT);
        MoveCategory damageClass = MoveCategory.valueOf(rawDamageClass);

        Integer power = nullablePositiveInt(raw, "power");
        Integer accuracy = nullablePositiveInt(raw, "accuracy");
        Integer rawPp = nullablePositiveInt(raw, "pp");
        int pp = rawPp != null ? rawPp : 5;
        int priority = intOrDefault(raw, "priority", 0);

        String target = raw.has("target") && raw.get("target").isJsonObject()
            ? raw.getAsJsonObject("target").get("name").getAsString()
            : "selected-pokemon";

        MoveMeta meta = normalizeMoveMeta(raw.get("meta"));
        List<StatChange> statChanges = normalizeStatChanges(raw.getAsJsonArray("stat_changes"));

        return Optional.of(new MoveEntry(
            id, slug, displayName, element, damageClass,
            power, accuracy, pp, priority, target, meta, statChanges
        ));
    }

    public static int resolveDefaultPokemonId(JsonObject speciesRaw)
    {
        JsonArray varieties = speciesRaw.getAsJsonArray("varieties");
        if (varieties == null || varieties.isEmpty())
        {
            throw new IllegalArgumentException("Species has no varieties: " + speciesRaw.get("name"));
        }
        for (JsonElement elem : varieties)
        {
            JsonObject variety = elem.getAsJsonObject();
            if (variety.has("is_default") && variety.get("is_default").getAsBoolean())
            {
                String url = variety.getAsJsonObject("pokemon").get("url").getAsString();
                return PokeApiClient.extractIdFromUrl(url);
            }
        }
        String fallbackUrl = varieties.get(0).getAsJsonObject().getAsJsonObject("pokemon").get("url").getAsString();
        return PokeApiClient.extractIdFromUrl(fallbackUrl);
    }

    public static PokemonEntry normalizePokemon(
        JsonObject speciesRaw,
        JsonObject pokemonRaw,
        Map<String, MoveEntry> moveBySlug,
        Map<String, CompilationStatus> moveStatusBySlug,
        Set<String> validAbilitySlugs,
        Set<String> activeAbilitySlugs,
        CuratedPokemonOverride override)
    {
        int speciesId = speciesRaw.get("id").getAsInt();
        String speciesSlug = speciesRaw.get("name").getAsString().trim().toLowerCase(Locale.ROOT);
        String formSlug = pokemonRaw.get("name").getAsString().trim().toLowerCase(Locale.ROOT);
        boolean isDefaultForm = !pokemonRaw.has("is_default") || pokemonRaw.get("is_default").getAsBoolean();
        String displayName = extractEnglishName(speciesRaw.getAsJsonArray("names"), speciesSlug);

        List<Element> types = extractTypes(pokemonRaw.getAsJsonArray("types"));
        BaseStats baseStats = extractBaseStats(pokemonRaw.getAsJsonArray("stats"));

        String abilitySlug = selectAbilitySlug(pokemonRaw.getAsJsonArray("abilities"), validAbilitySlugs, activeAbilitySlugs, override);
        List<String> moves = selectMoveSlugs(pokemonRaw.getAsJsonArray("moves"), types, moveBySlug, moveStatusBySlug, override);

        return new PokemonEntry(
            speciesId, speciesSlug, formSlug, isDefaultForm,
            displayName, types, baseStats, abilitySlug, moves
        );
    }

    private static MoveMeta normalizeMoveMeta(JsonElement metaElem)
    {
        if (metaElem == null || metaElem.isJsonNull() || !metaElem.isJsonObject())
        {
            return null;
        }
        JsonObject m = metaElem.getAsJsonObject();
        String category = m.has("category") && m.get("category").isJsonObject()
            ? m.getAsJsonObject("category").get("name").getAsString()
            : "unique";
        String ailment = m.has("ailment") && m.get("ailment").isJsonObject()
            ? m.getAsJsonObject("ailment").get("name").getAsString()
            : "none";
        int ailmentChance = intOrDefault(m, "ailment_chance", 0);
        Integer minHits = nullablePositiveInt(m, "min_hits");
        Integer maxHits = nullablePositiveInt(m, "max_hits");
        int drain = intOrDefault(m, "drain", 0);
        int healing = intOrDefault(m, "healing", 0);
        int critRate = intOrDefault(m, "crit_rate", 0);
        int flinchChance = intOrDefault(m, "flinch_chance", 0);
        int statChance = intOrDefault(m, "stat_chance", 0);

        return new MoveMeta(
            category, ailment, ailmentChance, minHits, maxHits,
            drain, healing, critRate, flinchChance, statChance
        );
    }

    private static List<StatChange> normalizeStatChanges(JsonArray array)
    {
        if (array == null || array.isEmpty())
        {
            return List.of();
        }
        List<StatChange> list = new ArrayList<>(array.size());
        for (JsonElement elem : array)
        {
            JsonObject obj = elem.getAsJsonObject();
            int change = obj.get("change").getAsInt();
            String stat = obj.getAsJsonObject("stat").get("name").getAsString();
            list.add(new StatChange(stat, change));
        }
        return list;
    }

    private static List<Element> extractTypes(JsonArray typesArray)
    {
        List<JsonObject> slots = new ArrayList<>(typesArray.size());
        for (JsonElement elem : typesArray)
        {
            slots.add(elem.getAsJsonObject());
        }
        slots.sort(Comparator.comparingInt(o -> intOrDefault(o, "slot", 1)));

        List<Element> elements = new ArrayList<>(slots.size());
        for (JsonObject slot : slots)
        {
            String typeName = slot.getAsJsonObject("type").get("name").getAsString().trim().toUpperCase(Locale.ROOT);
            elements.add(Element.valueOf(typeName));
        }
        return elements;
    }

    private static BaseStats extractBaseStats(JsonArray statsArray)
    {
        Map<String, Integer> byName = new HashMap<>();
        for (JsonElement elem : statsArray)
        {
            JsonObject entry = elem.getAsJsonObject();
            String statName = entry.getAsJsonObject("stat").get("name").getAsString();
            int baseStat = entry.get("base_stat").getAsInt();
            byName.put(statName, baseStat);
        }
        return new BaseStats(
            byName.getOrDefault("hp", 50),
            byName.getOrDefault("attack", 50),
            byName.getOrDefault("defense", 50),
            byName.getOrDefault("special-attack", 50),
            byName.getOrDefault("special-defense", 50),
            byName.getOrDefault("speed", 50)
        );
    }

    private static String selectAbilitySlug(
        JsonArray abilitiesArray,
        Set<String> validAbilitySlugs,
        Set<String> activeAbilitySlugs,
        CuratedPokemonOverride override)
    {
        if (override != null && override.abilitySlug() != null && validAbilitySlugs.contains(override.abilitySlug()))
        {
            return override.abilitySlug();
        }
        if (abilitiesArray == null || abilitiesArray.isEmpty())
        {
            return null;
        }

        List<JsonObject> entries = new ArrayList<>(abilitiesArray.size());
        for (JsonElement elem : abilitiesArray)
        {
            entries.add(elem.getAsJsonObject());
        }
        entries.sort(Comparator
            .comparing((JsonObject o) -> o.has("is_hidden") && o.get("is_hidden").getAsBoolean())
            .thenComparingInt(o -> intOrDefault(o, "slot", 99)));

        // ADR-0002 §7: prefer first non-hidden Active Ability, else fallback to lowest-slot cataloged ability
        for (JsonObject entry : entries)
        {
            boolean hidden = entry.has("is_hidden") && entry.get("is_hidden").getAsBoolean();
            String slug = entry.getAsJsonObject("ability").get("name").getAsString().trim().toLowerCase(Locale.ROOT);
            if (!hidden && activeAbilitySlugs.contains(slug) && validAbilitySlugs.contains(slug))
            {
                return slug;
            }
        }
        for (JsonObject entry : entries)
        {
            String slug = entry.getAsJsonObject("ability").get("name").getAsString().trim().toLowerCase(Locale.ROOT);
            if (validAbilitySlugs.contains(slug))
            {
                return slug;
            }
        }
        return null;
    }

    private static List<String> selectMoveSlugs(
        JsonArray movesArray,
        List<Element> types,
        Map<String, MoveEntry> moveBySlug,
        Map<String, CompilationStatus> moveStatusBySlug,
        CuratedPokemonOverride override)
    {
        if (override != null && override.moves() != null && !override.moves().isEmpty())
        {
            List<String> validOverrides = override.moves().stream()
                .filter(moveBySlug::containsKey)
                .distinct()
                .limit(4)
                .toList();
            if (!validOverrides.isEmpty())
            {
                return validOverrides;
            }
        }

        Set<String> levelUp50 = new LinkedHashSet<>();
        Set<String> allLearnset = new LinkedHashSet<>();

        if (movesArray != null)
        {
            for (JsonElement elem : movesArray)
            {
                JsonObject moveObj = elem.getAsJsonObject();
                String slug = moveObj.getAsJsonObject("move").get("name").getAsString().trim().toLowerCase(Locale.ROOT);
                if ("struggle".equals(slug) || !moveBySlug.containsKey(slug))
                {
                    continue;
                }
                allLearnset.add(slug);

                JsonArray details = moveObj.getAsJsonArray("version_group_details");
                if (details != null)
                {
                    for (JsonElement dElem : details)
                    {
                        JsonObject detail = dElem.getAsJsonObject();
                        String method = detail.has("move_learn_method") && detail.get("move_learn_method").isJsonObject()
                            ? detail.getAsJsonObject("move_learn_method").get("name").getAsString()
                            : "";
                        int level = intOrDefault(detail, "level_learned_at", 0);
                        if ("level-up".equals(method) && level <= 50)
                        {
                            levelUp50.add(slug);
                        }
                    }
                }
            }
        }

        List<String> playableLevel50 = filterPlayable(levelUp50, moveStatusBySlug);
        List<String> playableAll = filterPlayable(allLearnset, moveStatusBySlug);

        List<String> candidatePool;
        if (playableLevel50.size() >= 4)
        {
            candidatePool = playableLevel50;
        }
        else if (!playableAll.isEmpty())
        {
            LinkedHashSet<String> combined = new LinkedHashSet<>(playableLevel50);
            combined.addAll(playableAll);
            candidatePool = new ArrayList<>(combined);
        }
        else if (!allLearnset.isEmpty())
        {
            // ADR-0003 §4: retain authentic UNSUPPORTED slug only when species has 0 playable moves (e.g. Ditto/Unown)
            candidatePool = new ArrayList<>(allLearnset);
        }
        else
        {
            return List.of("tackle");
        }

        candidatePool.sort(Comparator
            .comparingInt((String slug) -> scoreMove(moveBySlug.get(slug), types)).reversed()
            .thenComparing(Comparator.naturalOrder()));

        return candidatePool.stream().limit(4).toList();
    }

    private static List<String> filterPlayable(Set<String> slugs, Map<String, CompilationStatus> statusBySlug)
    {
        List<String> playable = new ArrayList<>();
        for (String slug : slugs)
        {
            CompilationStatus status = statusBySlug.getOrDefault(slug, CompilationStatus.UNSUPPORTED);
            if (status != CompilationStatus.UNSUPPORTED)
            {
                playable.add(slug);
            }
        }
        return playable;
    }

    private static int scoreMove(MoveEntry move, List<Element> types)
    {
        if (move == null)
        {
            return 0;
        }
        int power = move.power() != null ? move.power() : 0;
        boolean stab = types.contains(move.element());
        if (power > 0)
        {
            return (stab ? 1000 : 500) + power;
        }
        return 200;
    }

    private static String extractEnglishName(JsonArray namesArray, String fallbackSlug)
    {
        if (namesArray != null)
        {
            for (JsonElement elem : namesArray)
            {
                JsonObject item = elem.getAsJsonObject();
                JsonObject lang = item.getAsJsonObject("language");
                if (lang != null && "en".equals(lang.get("name").getAsString()))
                {
                    String name = item.get("name").getAsString().trim();
                    if (!name.isEmpty())
                    {
                        return name;
                    }
                }
            }
        }
        return titleCaseSlug(fallbackSlug);
    }

    private static String extractAbilityShortEffect(JsonObject raw)
    {
        JsonArray effectEntries = raw.getAsJsonArray("effect_entries");
        if (effectEntries != null)
        {
            for (JsonElement elem : effectEntries)
            {
                JsonObject entry = elem.getAsJsonObject();
                JsonObject lang = entry.getAsJsonObject("language");
                if (lang != null && "en".equals(lang.get("name").getAsString()))
                {
                    String shortEff = entry.has("short_effect") && !entry.get("short_effect").isJsonNull()
                        ? normalizeWhitespace(entry.get("short_effect").getAsString())
                        : "";
                    if (!shortEff.isEmpty())
                    {
                        return shortEff;
                    }
                    String fullEff = entry.has("effect") && !entry.get("effect").isJsonNull()
                        ? normalizeWhitespace(entry.get("effect").getAsString())
                        : "";
                    if (!fullEff.isEmpty())
                    {
                        return fullEff;
                    }
                }
            }
        }

        // Gen VIII/IX fallback: latest English flavor_text_entries entry
        JsonArray flavorEntries = raw.getAsJsonArray("flavor_text_entries");
        String latestFlavor = "";
        if (flavorEntries != null)
        {
            for (JsonElement elem : flavorEntries)
            {
                JsonObject entry = elem.getAsJsonObject();
                JsonObject lang = entry.getAsJsonObject("language");
                if (lang != null && "en".equals(lang.get("name").getAsString())
                    && entry.has("flavor_text") && !entry.get("flavor_text").isJsonNull())
                {
                    String text = normalizeWhitespace(entry.get("flavor_text").getAsString());
                    if (!text.isEmpty())
                    {
                        latestFlavor = text;
                    }
                }
            }
        }
        return latestFlavor;
    }

    private static String normalizeWhitespace(String text)
    {
        return text.replace('\n', ' ').replace('\f', ' ').replaceAll("\\s+", " ").trim();
    }

    private static String titleCaseSlug(String slug)
    {
        String[] parts = slug.split("-");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++)
        {
            if (parts[i].isEmpty())
            {
                continue;
            }
            if (sb.length() > 0)
            {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(parts[i].charAt(0)));
            if (parts[i].length() > 1)
            {
                sb.append(parts[i].substring(1));
            }
        }
        return sb.toString();
    }

    private static Integer nullablePositiveInt(JsonObject obj, String key)
    {
        if (!obj.has(key) || obj.get(key).isJsonNull())
        {
            return null;
        }
        int val = obj.get(key).getAsInt();
        return val > 0 ? val : null;
    }

    private static int intOrDefault(JsonObject obj, String key, int defaultValue)
    {
        if (!obj.has(key) || obj.get(key).isJsonNull())
        {
            return defaultValue;
        }
        return obj.get(key).getAsInt();
    }
}
