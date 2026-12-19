package org.jd.core.v1.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.ByteBuffer;

import org.apache.bcel.Const;
import org.apache.bcel.generic.BranchInstruction;
import org.apache.bcel.generic.ClassGenException;
import org.apache.bcel.generic.IINC;
import org.apache.bcel.generic.ILOAD;
import org.apache.bcel.generic.ISTORE;
import org.apache.bcel.generic.RET;
import org.apache.bcel.generic.Select;
import org.junit.Test;

import jd.core.process.analyzer.instruction.bytecode.util.DecodedMethod;

public class DecodedMethodTest {
    @Test
    public void preservesOriginalOpcodesAndOffsets() {
        byte[] code = {(byte) Const.ILOAD_0, (byte) Const.WIDE, (byte) Const.ILOAD,
                1, 0, (byte) Const.WIDE, (byte) Const.IINC, 1, 0, -1, -2,
                (byte) Const.RETURN};
        try (DecodedMethod method = new DecodedMethod(code)) {
            assertEquals(4, method.instructions().size());
            assertEquals(Const.ILOAD_0, method.rawOpcode(0));
            assertEquals(0, ((ILOAD) method.instructionAt(0).getInstruction()).getIndex());
            assertEquals(Const.WIDE, method.rawOpcode(1));
            assertEquals(256, ((ILOAD) method.instructionAt(1).getInstruction()).getIndex());
            assertEquals(4, method.length(1));
            assertEquals(4, method.lastByteOffset(1));
            assertEquals(5, method.endOffsetExclusive(1));
            IINC increment = (IINC) method.instructionAt(5).getInstruction();
            assertEquals(256, increment.getIndex());
            assertEquals(-2, increment.getIncrement());
            assertEquals(6, method.length(5));
            assertEquals(10, method.lastByteOffset(5));
            assertEquals(11, method.endOffsetExclusive(5));
            assertEquals(code.length, method.endOffsetExclusive(11));
            assertNull(method.instructionAt(2));
            assertNull(method.instructionAt(code.length));
        }
    }

    @Test
    public void wideStoreAndRet() {
        byte[] code = {(byte) Const.WIDE, (byte) Const.ISTORE, 1, 0,
                (byte) Const.WIDE, (byte) Const.RET, 1, 1};
        try (DecodedMethod method = new DecodedMethod(code)) {
            assertEquals(256, ((ISTORE) method.instructionAt(0).getInstruction()).getIndex());
            assertEquals(257, ((RET) method.instructionAt(4).getInstruction()).getIndex());
            assertEquals(Const.WIDE, method.rawOpcode(4));
            assertEquals(3, method.lastByteOffset(0));
            assertEquals(4, method.endOffsetExclusive(0));
            assertEquals(7, method.lastByteOffset(4));
            assertEquals(8, method.endOffsetExclusive(4));
        }
    }

    @Test
    public void rejectsUnresolvableBranches() {
        byte[] code = {(byte) Const.GOTO, 0, 1, (byte) Const.RETURN};
        assertThrows(ClassGenException.class, () -> new DecodedMethod(code));
    }

    @Test
    public void snapshotAndInvalidOffsets() {
        byte[] code = {(byte) Const.NOP, (byte) Const.RETURN};
        try (DecodedMethod method = new DecodedMethod(code)) {
            code[0] = (byte) Const.ICONST_0;
            assertEquals(Const.NOP, method.rawOpcode(0));
            assertEquals(Const.NOP, method.instructionAt(0).getInstruction().getOpcode());
            assertNull(method.instructionAt(-1));
            assertNull(method.instructionAt(100));
            assertThrows(IllegalArgumentException.class, () -> method.length(2));
            assertThrows(UnsupportedOperationException.class, () -> method.instructions().clear());
        }
    }

    @Test
    public void emptyCodeAndClosedView() {
        DecodedMethod method = new DecodedMethod(new byte[0]);
        assertTrue(method.instructions().isEmpty());
        assertNull(method.instructionAt(0));
        method.close();
        method.close();
        assertThrows(IllegalStateException.class, method::instructions);
        assertThrows(IllegalStateException.class, () -> method.instructionAt(0));
    }

    @Test
    public void separatesPhysicalNextOffsetFromBranchTarget() {
        byte[] code = {(byte) Const.GOTO, 0, 4, (byte) Const.NOP,
                (byte) Const.GOTO, -1, -4};
        try (DecodedMethod method = new DecodedMethod(code)) {
            BranchInstruction forward = (BranchInstruction) method.instructionAt(0).getInstruction();
            BranchInstruction backward = (BranchInstruction) method.instructionAt(4).getInstruction();
            assertSame(method.instructionAt(4), forward.getTarget());
            assertSame(method.instructionAt(0), backward.getTarget());
            assertEquals(3, method.endOffsetExclusive(0));
            assertEquals(7, method.endOffsetExclusive(4));
        }
    }

    @Test
    public void largeForwardAndBackwardBranches() {
        int start = 3;
        int target = 32772;
        byte[] code = new byte[target + 5];
        ByteBuffer bytes = ByteBuffer.wrap(code);
        bytes.position(start);
        bytes.put((byte) Const.GOTO_W).putInt(target - start);
        bytes.position(target);
        bytes.put((byte) Const.GOTO_W).putInt(start - target);
        try (DecodedMethod method = new DecodedMethod(code)) {
            BranchInstruction forward = (BranchInstruction) method.instructionAt(start).getInstruction();
            BranchInstruction backward = (BranchInstruction) method.instructionAt(target).getInstruction();
            assertSame(method.instructionAt(target), forward.getTarget());
            assertSame(method.instructionAt(start), backward.getTarget());
            assertEquals(5, method.length(start));
            assertEquals(code.length, method.endOffsetExclusive(target));
        }
    }

    @Test
    public void switchesAtEveryAlignment() {
        for (int offset = 0; offset < 4; offset++) {
            checkSwitch(offset, Const.TABLESWITCH, new int[] {-2, -1});
            checkSwitch(offset, Const.LOOKUPSWITCH, new int[] {-7, 100000});
        }
    }

    private static void checkSwitch(int offset, int opcode, int[] keys) {
        int aligned = (offset + 4) & ~3;
        int end = aligned + (opcode == Const.TABLESWITCH ? 20 : 24);
        byte[] code = new byte[end + 2];
        ByteBuffer bytes = ByteBuffer.wrap(code);
        bytes.position(offset);
        bytes.put((byte) opcode);
        bytes.position(aligned);
        bytes.putInt(end - offset);
        if (opcode == Const.TABLESWITCH) {
            bytes.putInt(keys[0]).putInt(keys[1]);
            bytes.putInt(end - offset).putInt(end + 1 - offset);
        } else {
            bytes.putInt(2);
            bytes.putInt(keys[0]).putInt(end - offset);
            bytes.putInt(keys[1]).putInt(end + 1 - offset);
        }
        bytes.put((byte) Const.RETURN).put((byte) Const.RETURN);

        try (DecodedMethod method = new DecodedMethod(code)) {
            Select select = (Select) method.instructionAt(offset).getInstruction();
            assertArrayEquals(keys, select.getMatchs());
            assertSame(method.instructionAt(end), select.getTarget());
            assertSame(method.instructionAt(end), select.getTargets()[0]);
            assertSame(method.instructionAt(end + 1), select.getTargets()[1]);
            assertEquals(opcode, method.rawOpcode(offset));
            assertEquals(end - offset, method.length(offset));
            assertEquals(end - 1, method.lastByteOffset(offset));
            assertEquals(end, method.endOffsetExclusive(offset));
            assertNull(method.instructionAt(end - 1));
        }
    }
}
