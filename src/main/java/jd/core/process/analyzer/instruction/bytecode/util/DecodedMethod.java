package jd.core.process.analyzer.instruction.bytecode.util;

import java.util.Arrays;
import java.util.List;

import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;

/**
 * An offset-indexed view of a complete JVM method's bytecode, decoded once by BCEL.
 * Offsets refer to the original bytes, including compact and wide opcodes.
 *
 * <p>The returned BCEL handles and instructions are borrowed: callers must not
 * modify them or retain them after this view is closed. If the working bytecode
 * changes, create a new view. This class is not thread-safe.</p>
 *
 * <p>Unlike the legacy offset helpers, this view requires complete, decodable
 * bytecode with resolvable branch targets.</p>
 */
public final class DecodedMethod implements AutoCloseable {
    private final byte[] code;
    private final InstructionList instructionList;
    private final List<InstructionHandle> handles;
    private final int[] positions;
    private boolean closed;

    /**
     * Decodes a snapshot of the supplied bytecode.
     *
     * @param code complete method bytecode
     */
    public DecodedMethod(byte[] code) {
        this.code = code.clone();
        instructionList = new InstructionList(this.code);
        handles = List.of(instructionList.getInstructionHandles());
        positions = instructionList.getInstructionPositions();
    }

    /**
     * @return the borrowed instruction handles in bytecode order
     */
    public List<InstructionHandle> instructions() {
        ensureOpen();
        return handles;
    }

    /**
     * @param offset a bytecode offset
     * @return the instruction starting at that offset, or null if none starts there
     */
    public InstructionHandle instructionAt(int offset) {
        ensureOpen();
        int index = Arrays.binarySearch(positions, offset);
        return index >= 0 ? handles.get(index) : null;
    }

    /**
     * @param offset an instruction's start offset
     * @return the original unsigned opcode byte, including WIDE if present
     */
    public int rawOpcode(int offset) {
        requireInstruction(offset);
        return code[offset] & 255;
    }

    /**
     * @param offset an instruction's start offset
     * @return the physical next instruction's offset, or the code length for
     *         the last instruction (never a branch target)
     */
    public int endOffsetExclusive(int offset) {
        InstructionHandle next = requireInstruction(offset).getNext();
        return next == null ? code.length : next.getPosition();
    }

    /**
     * @param offset an instruction's start offset
     * @return the offset of its last byte
     */
    public int lastByteOffset(int offset) {
        return endOffsetExclusive(offset) - 1;
    }

    /**
     * @param offset an instruction's start offset
     * @return its encoded length in bytes
     */
    public int length(int offset) {
        return endOffsetExclusive(offset) - offset;
    }

    private InstructionHandle requireInstruction(int offset) {
        InstructionHandle handle = instructionAt(offset);
        if (handle == null) {
            throw new IllegalArgumentException("No instruction at offset " + offset);
        }
        return handle;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Decoded method is closed");
        }
    }

    @Override
    public void close() {
        if (!closed) {
            instructionList.dispose();
            closed = true;
        }
    }
}
