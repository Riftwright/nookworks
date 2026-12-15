package dev.nookworks.port.transfer;

import java.util.Objects;

/** Stand-in for NeoForge 26.3's {@code transfer.EmptyResourceHandler}: no places, nothing in, nothing out. */
public final class EmptyResourceHandler<T extends Resource> implements ResourceHandler<T> {
    private static final EmptyResourceHandler<?> INSTANCE = new EmptyResourceHandler<>();

    private EmptyResourceHandler() {}

    @SuppressWarnings("unchecked")
    public static <T extends Resource> EmptyResourceHandler<T> instance() {
        return (EmptyResourceHandler<T>) INSTANCE;
    }

    @Override
    public int size() {
        return 0;
    }

    @Override
    public int insert(int index, T resource, int amount, TransactionContext transaction) {
        return Objects.checkIndex(index, 0);
    }

    @Override
    public int extract(int index, T resource, int amount, TransactionContext transaction) {
        return Objects.checkIndex(index, 0);
    }

    @Override
    public T getResource(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    @Override
    public long getAmountAsLong(int index) {
        return Objects.checkIndex(index, 0);
    }

    @Override
    public long getCapacityAsLong(int index, T resource) {
        return Objects.checkIndex(index, 0);
    }

    @Override
    public boolean isValid(int index, T resource) {
        return Objects.checkIndex(index, 0) < 0;
    }
}
