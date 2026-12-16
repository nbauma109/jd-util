package org.jd.core.v1.util;

import static org.junit.Assert.assertEquals;

import org.apache.bcel.Const;
import org.junit.Test;

import jd.core.process.analyzer.instruction.bytecode.util.ByteCodeUtil;

public class ByteCodeUtilWideOffsetTest {
    @Test
    public void lastByteOfAWideIncrement() {
        // wide iinc: the opcode, the modified opcode, a 2 byte index and a 2 byte constant
        byte[] code = {(byte) Const.WIDE, (byte) Const.IINC, 1, 0, 0, 5, (byte) Const.RETURN};

        assertEquals(5, ByteCodeUtil.nextWideOffset(code, 0));
    }

    @Test
    public void lastByteOfAWideLoad() {
        // wide iload: the opcode, the modified opcode and a 2 byte index
        byte[] code = {(byte) Const.WIDE, (byte) Const.ILOAD, 1, 0, (byte) Const.RETURN};

        assertEquals(3, ByteCodeUtil.nextWideOffset(code, 0));
    }

    @Test
    public void wideInstructionWhichFollowsAnOtherOne() {
        byte[] code = {(byte) Const.NOP, (byte) Const.WIDE, (byte) Const.ISTORE, 1, 0, (byte) Const.RETURN};

        assertEquals(4, ByteCodeUtil.nextInstructionOffset(code, 1));
    }
}
