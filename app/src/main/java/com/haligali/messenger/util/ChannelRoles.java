package com.haligali.messenger.util;

import org.jxmpp.jid.EntityFullJid;
import org.jivesoftware.smackx.muc.Affiliate;
import org.jivesoftware.smackx.muc.MUCRole;
import org.jivesoftware.smackx.muc.MultiUserChat;
import org.jivesoftware.smackx.muc.Occupant;

import java.util.List;

/**
 * Viewer role inside a channel (MUC room), read from XEP-0045 affiliations.
 *
 * Channels are one-way: the owner and admins publish, subscribers only read.
 * The room itself enforces this (moderated + members-only); this helper only
 * decides what the client shows, and must never be treated as the authority.
 */
public final class ChannelRoles {
    public enum Role { OWNER, ADMIN, SUBSCRIBER, UNKNOWN }

    private ChannelRoles() {}

    public static Role resolve(MultiUserChat muc, String ownBareJid) {
        if (muc == null || ownBareJid == null || ownBareJid.isEmpty()) return Role.UNKNOWN;
        try {
            if (contains(muc.getOwners(), ownBareJid)) return Role.OWNER;
        } catch (Throwable ignored) {}
        try {
            if (contains(muc.getAdmins(), ownBareJid)) return Role.ADMIN;
        } catch (Throwable ignored) {}
        try {
            if (contains(muc.getMembers(), ownBareJid)) return Role.SUBSCRIBER;
        } catch (Throwable ignored) {}
        // Affiliation lists may be forbidden for a plain member; the occupant
        // role still tells us whether posting is allowed (visitor = no voice).
        try {
            for (EntityFullJid full : muc.getOccupants()) {
                if (!ownBareJid.equalsIgnoreCase(full.asBareJid().toString())) continue;
                Occupant me = muc.getOccupant(full);
                if (me == null) continue;
                MUCRole role = me.getRole();
                if (role == MUCRole.moderator || role == MUCRole.participant) return Role.ADMIN;
                if (role == MUCRole.visitor) return Role.SUBSCRIBER;
            }
        } catch (Throwable ignored) {}
        return Role.UNKNOWN;
    }

    /** Owner or admin: may publish posts. */
    public static boolean canPublish(Role role) {
        return role == Role.OWNER || role == Role.ADMIN;
    }

    private static boolean contains(List<Affiliate> list, String ownBareJid) {
        if (list == null) return false;
        for (Affiliate a : list) {
            try {
                if (a.getJid() != null
                        && ownBareJid.equalsIgnoreCase(a.getJid().asBareJid().toString())) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }
}
