package io.github.highverve.villagevoices;

import io.github.highverve.actiontext.ActionTextApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.raid.Raider;

/** Who a mob is, as far as the AI is concerned: name, role, personality and speaking rules. */
final class Persona {
    /** Mostly warm temperaments for the main trait... */
    private static final String[] WARM = {"cheerful", "kind", "gentle", "warm", "easygoing", "curious", "earnest",
            "chatty", "good-humored", "generous", "optimistic", "helpful", "playful", "patient", "polite", "witty",
            "dreamy", "gossipy", "enthusiastic", "sweet-natured"};
    /** ...and a second trait that adds some texture. */
    private static final String[] TEXTURE = {"shy", "proud", "nervous", "dry-humored", "practical", "superstitious",
            "boastful", "absent-minded", "stubborn", "fussy", "blunt", "weary", "grumpy", "stern", "anxious",
            "nosy", "sentimental", "forgetful", "cautious", "dramatic", "chatty", "humble", "clumsy", "thoughtful"};
    /** How they first treat a traveler (weighted towards friendly). */
    private static final String[] DISPOSITION = {
            "friendly and welcoming to travelers", "friendly and welcoming to travelers",
            "friendly and welcoming to travelers", "glad of company and eager to chat",
            "glad of company and eager to chat", "polite but a little reserved with strangers",
            "polite but a little reserved with strangers", "helpful, happy to give directions and advice",
            "helpful, happy to give directions and advice", "a bit wary of strangers at first, but warms up quickly"};
    private static final String[] QUIRKS = {"always talks about the weather", "knows every path around the village",
            "hums while working", "collects shiny pebbles", "is afraid of the dark", "brags about their work",
            "worries about the crops", "loves telling old village legends", "dreams of seeing the ocean",
            "keeps track of every visitor", "is fond of the iron golem", "uses big words slightly wrong",
            "is always hungry", "thinks every night noise is a ghost", "wants to travel someday",
            "gives unasked-for advice", "complains about their back", "is proud of their family",
            "loves a good rumor", "counts everything twice"};
    private static final String[] LEVELS = {"", "a novice", "an apprentice", "a journeyman", "an expert", "a master"};
    static final Pattern TRADE_WORDS = Pattern.compile(
            "(?i)\\b(trade|trades|trading|trader|sell|sells|selling|buy|buying|price|prices|emeralds?|customers?|wares|goods|deal|bargain|shop)\\b");

    final Mob mob;
    final UUID uuid;
    final String name;
    /** "villager", "wandering trader", "Iron Golem"... */
    final String kind;
    /** Job label as the player sees it ("Scholar"), or null. */
    final String job;
    /** Speaks in words (otherwise only canned sound lines). */
    final boolean speaks;
    final boolean child;
    /** Villager without a trade (unemployed or nitwit): never talks about selling. */
    final boolean jobless;

    private Persona(Mob mob) {
        this.mob = mob;
        this.uuid = mob.getUUID();
        this.child = mob.isBaby();
        String typeName = mob.getType().getDescription().getString();
        this.name = mob.hasCustomName() ? mob.getCustomName().getString() : typeName;
        String j = null;
        boolean noJob = false;
        if (mob instanceof Villager v) {
            VillagerProfession p = v.getVillagerData().getProfession();
            noJob = p == VillagerProfession.NONE || p == VillagerProfession.NITWIT;
            if (!noJob) {
                ResourceLocation key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(p);
                j = professionLabel(key);
                int lvl = Math.max(1, Math.min(5, v.getVillagerData().getLevel()));
                j = LEVELS[lvl] + " " + j;
            }
        }
        this.job = j;
        this.jobless = mob instanceof Villager && (noJob || child);
        if (mob instanceof WanderingTrader) {
            this.kind = "wandering trader";
        } else if (mob instanceof Villager) {
            this.kind = child ? "village child" : "villager";
        } else {
            this.kind = typeName;
        }
        this.speaks = speaksWords(mob);
    }

    static Persona of(Mob mob) {
        return new Persona(mob);
    }

    static boolean speaksWords(Mob mob) {
        if (mob instanceof AbstractVillager) {
            return true;
        }
        if (mob instanceof Raider && mob.getType().is(EntityTypeTags.ILLAGER)) {
            return true;
        }
        return VoicesSettings.get().aiSpeakingMobs.contains(ActionTextApi.mobId(mob));
    }

    /** Can the player talk to this mob at all? Villagers, illagers and speaking mobs, or anything with a name. */
    static boolean talkable(Mob mob) {
        return mob.isAlive() && (speaksWords(mob) || mob.hasCustomName());
    }

    static String professionLabel(ResourceLocation key) {
        String[] keys = {"entity.minecraft.villager." + key.getPath(),
                "entity.minecraft.villager." + key.getNamespace() + "." + key.getPath(),
                "entity." + key.getNamespace() + ".villager." + key.getPath()};
        for (String k : keys) {
            if (I18n.exists(k)) {
                return I18n.get(k);
            }
        }
        String p = key.getPath().replace('_', ' ');
        return p.isEmpty() ? "worker" : Character.toUpperCase(p.charAt(0)) + p.substring(1);
    }

    /** Stable personality from the mob's UUID. */
    String traits() {
        String[] t = traitParts(uuid);
        return t[0] + " and " + t[1] + "; " + t[2];
    }

    /** {warm trait, texture trait, quirk}, fixed by the mob's UUID. */
    static String[] traitParts(UUID uuid) {
        Random r = new Random(uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits());
        String a = WARM[r.nextInt(WARM.length)];
        String b = TEXTURE[r.nextInt(TEXTURE.length)];
        return new String[] {a, b, QUIRKS[r.nextInt(QUIRKS.length)]};
    }

    /** How this character treats the traveler at first (hostile illagers excepted). */
    String disposition() {
        Random r = new Random(uuid.getLeastSignificantBits() * 31 + uuid.getMostSignificantBits());
        return DISPOSITION[r.nextInt(DISPOSITION.length)];
    }

    /** One line describing the mob, e.g. "Marlo, a journeyman Scholar (villager)". */
    String describe() {
        StringBuilder sb = new StringBuilder(name);
        if (job != null) {
            sb.append(", ").append(job);
            sb.append(" (").append(kind).append(")");
        } else if (!name.equalsIgnoreCase(kind)) {
            sb.append(", ").append(article(kind)).append(" ").append(kind);
            if (mob instanceof Villager && !child) {
                sb.append(" with no job yet");
            }
        }
        return sb.toString();
    }

    /** Speaking rules for this character. */
    String rules() {
        List<String> r = new ArrayList<>();
        if (child) {
            r.add(name + " is a child: playful, simple words, easily excited. Never talks about trading or selling.");
        } else if (jobless) {
            r.add(name + " has no job. Never talks about trading, selling, buying, prices, customers or goods (asking a few emeralds for a favor, like guiding someone, is fine).");
        } else if (mob instanceof WanderingTrader) {
            r.add(name + " is a traveling merchant passing through, mysterious and well traveled.");
        } else if (mob instanceof Raider) {
            r.add(name + " is a hostile illager who despises villagers and outsiders; menacing and scornful.");
        } else if (job != null) {
            r.add(name + " takes pride in their work as a " + job.replaceFirst("^\\S+ ", "") + ".");
        }
        return String.join(" ", r);
    }

    static String article(String word) {
        return word.isEmpty() || "aeiouAEIOU".indexOf(word.charAt(0)) < 0 ? "a" : "an";
    }

    static String firstName(String full) {
        int i = full.indexOf(' ');
        return i < 0 ? full : full.substring(0, i);
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
