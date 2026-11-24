package org.sbpo2025.challenge;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the parent hands to the phase two child process: the instance and the phase one
 * solution, in one binary file.
 *
 * @param instance the instance being solved
 * @param start the phase one solution
 */
record PhaseTwoProblem(Instance instance, ChallengeSolution start) {

    void write(Path file) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            instance.writeTo(out);
            writeSet(out, start.orders());
            writeSet(out, start.aisles());
        }
    }

    static PhaseTwoProblem read(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            Instance instance = Instance.readFrom(in);
            Set<Integer> orders = readSet(in);
            Set<Integer> aisles = readSet(in);
            return new PhaseTwoProblem(instance, new ChallengeSolution(orders, aisles));
        }
    }

    private static void writeSet(DataOutputStream out, Set<Integer> values) throws IOException {
        out.writeInt(values.size());
        for (int value : new TreeSet<>(values)) {
            out.writeInt(value);
        }
    }

    private static Set<Integer> readSet(DataInputStream in) throws IOException {
        int size = in.readInt();
        Set<Integer> values = new TreeSet<>();
        for (int k = 0; k < size; k++) {
            values.add(in.readInt());
        }
        return values;
    }
}
