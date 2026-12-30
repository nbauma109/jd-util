/*
 * Copyright (c) 2025 Nicolas Baumann (@nbauma109)
 * This project is distributed under the GPLv3 license.
 * This is a Copyleft license that gives the user the right to use,
 * copy and modify the code freely for non-commercial purposes.
 */

package org.jd.core.v1.parser.util;

import org.jd.core.v1.model.javasyntax.declaration.ConstructorDeclaration;
import org.jd.core.v1.model.javasyntax.declaration.Declaration;
import org.jd.core.v1.model.javasyntax.declaration.FieldDeclaration;
import org.jd.core.v1.model.javasyntax.declaration.MemberDeclaration;
import org.jd.core.v1.model.javasyntax.declaration.StaticInitializerDeclaration;
import org.jd.core.v1.service.converter.classfiletojavasyntax.visitor.SearchFirstKnownLineNumberVisitor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.apache.bcel.Const.ACC_STATIC;

public class LineNumberUtilities {

    private LineNumberUtilities() {
    }

    /**
     * Sorts members by their first known line number, members without one going last.
     * <p>
     * Fields and initializer blocks are the exception: a field must be declared before the
     * initializers which read it, and initializers run in textual order. One without a line
     * number is therefore kept ahead of those which follow it in the source.
     */
    public static void sortMembersByFirstLineNumber(final List<MemberDeclaration> members) {
        if (members == null || members.size() < 2) {
            return;
        }

        final Map<MemberDeclaration, Integer> lineNumbers = new IdentityHashMap<>();
        for (final MemberDeclaration member : members) {
            lineNumbers.put(member, firstLineNumber(member));
        }
        // Static and instance initialization are ordered independently of each other
        placeUnnumberedInitializers(members, true, lineNumbers);
        placeUnnumberedInitializers(members, false, lineNumbers);

        members.sort(Comparator.comparing(lineNumbers::get));
    }

    /**
     * Gives each field or initializer block without a line number the one of the nearest
     * position, as late as possible, which leaves it in source order with its peers.
     */
    private static void placeUnnumberedInitializers(final List<MemberDeclaration> members, final boolean isStatic,
            final Map<MemberDeclaration, Integer> lineNumbers) {
        final List<MemberDeclaration> initializers = members.stream()
                .filter(member -> isInitializer(member, isStatic))
                .toList();
        final int[] lowestFollowing = new int[initializers.size()];
        int lowest = Integer.MAX_VALUE;

        for (int i = initializers.size() - 1; i >= 0; i--) {
            lowestFollowing[i] = lowest;
            lowest = Math.min(lowest, lineNumbers.get(initializers.get(i)));
        }

        int highestPreceding = 0;

        for (int i = 0; i < initializers.size(); i++) {
            final MemberDeclaration initializer = initializers.get(i);
            final int lineNumber = lineNumbers.get(initializer);
            if (lineNumber == Integer.MAX_VALUE) {
                // Never move it ahead of a peer which precedes it in the source
                lineNumbers.put(initializer, Math.max(highestPreceding, lowestFollowing[i]));
            } else {
                highestPreceding = Math.max(highestPreceding, lineNumber);
            }
        }
    }

    private static boolean isInitializer(final MemberDeclaration member, final boolean isStatic) {
        if (member instanceof FieldDeclaration field) {
            return ((field.getFlags() & ACC_STATIC) != 0) == isStatic;
        }
        if (member instanceof StaticInitializerDeclaration) {
            return isStatic;
        }
        // The parser models an instance initializer as an anonymous constructor
        return !isStatic && member instanceof ConstructorDeclaration constructor
                && (constructor.getFlags() & Declaration.FLAG_ANONYMOUS) != 0;
    }

    /**
     * @return the fields and initializer blocks which must keep their positions: those which run
     *         in textual order with a peer anchored to a line, that the layout could move them across
     */
    public static Set<MemberDeclaration> findOrderSensitiveInitializers(final Iterable<MemberDeclaration> members) {
        final Set<MemberDeclaration> result = Collections.newSetFromMap(new IdentityHashMap<>());

        for (final boolean isStatic : new boolean[] {true, false}) {
            final List<MemberDeclaration> initializers = new ArrayList<>();
            boolean anchored = false;

            for (final MemberDeclaration member : members) {
                if (isInitializer(member, isStatic)) {
                    initializers.add(member);
                    anchored |= firstLineNumber(member) != Integer.MAX_VALUE;
                }
            }

            if (anchored) {
                result.addAll(initializers);
            }
        }
        return result;
    }

    public static int firstLineNumber(final MemberDeclaration member) {
        if (member == null) {
            return Integer.MAX_VALUE;
        }

        final SearchFirstKnownLineNumberVisitor v = new SearchFirstKnownLineNumberVisitor();
        v.safeAccept(member);

        final int ln = v.getLineNumber();
        if (ln <= 0) {
            return Integer.MAX_VALUE;
        }
        return ln;
    }
}
