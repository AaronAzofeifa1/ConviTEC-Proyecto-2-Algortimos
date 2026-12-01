package com.convitec.structures;

import java.util.function.Consumer;

/**
 * Self-balancing binary search tree. For every node, the heights of its
 * subtrees differ by at most one, so search, insert and remove are O(log n).
 */
public final class AvlTree<K extends Comparable<K>, V> {

    private static final class Node<K, V> {
        private K key;
        private V value;
        private Node<K, V> left;
        private Node<K, V> right;
        private int height = 1;

        private Node(K key, V value) {
            this.key = key;
            this.value = value;
        }
    }

    private Node<K, V> root;
    private int size;

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public int height() {
        return height(root);
    }

    /** Returns the value stored under the key, or null if it does not exist. */
    public V find(K key) {
        requireKey(key);
        Node<K, V> current = root;
        while (current != null) {
            int comparison = key.compareTo(current.key);
            if (comparison == 0) {
                return current.value;
            }
            current = comparison < 0 ? current.left : current.right;
        }
        return null;
    }

    public boolean contains(K key) {
        return find(key) != null;
    }

    /** Inserts a new entry. Returns false if the key already exists. */
    public boolean insert(K key, V value) {
        requireKey(key);
        if (value == null) {
            throw new IllegalArgumentException("value must not be null");
        }
        int previousSize = size;
        root = insert(root, key, value);
        return size > previousSize;
    }

    /** Removes an entry. Returns false if the key does not exist. */
    public boolean remove(K key) {
        requireKey(key);
        int previousSize = size;
        root = remove(root, key);
        return size < previousSize;
    }

    /**
     * Visits every value in ascending key order.
     * The tree must not be modified during the traversal.
     */
    public void forEachInOrder(Consumer<V> action) {
        forEachInOrder(root, action);
    }

    private Node<K, V> insert(Node<K, V> node, K key, V value) {
        if (node == null) {
            size++;
            return new Node<>(key, value);
        }
        int comparison = key.compareTo(node.key);
        if (comparison < 0) {
            node.left = insert(node.left, key, value);
        } else if (comparison > 0) {
            node.right = insert(node.right, key, value);
        } else {
            return node;
        }
        return rebalance(node);
    }

    private Node<K, V> remove(Node<K, V> node, K key) {
        if (node == null) {
            return null;
        }
        int comparison = key.compareTo(node.key);
        if (comparison < 0) {
            node.left = remove(node.left, key);
        } else if (comparison > 0) {
            node.right = remove(node.right, key);
        } else if (node.left == null || node.right == null) {
            size--;
            return node.left != null ? node.left : node.right;
        } else {
            // Two children: copy the in-order successor here, then remove it.
            Node<K, V> successor = node.right;
            while (successor.left != null) {
                successor = successor.left;
            }
            node.key = successor.key;
            node.value = successor.value;
            node.right = remove(node.right, successor.key);
        }
        return rebalance(node);
    }

    /** Updates the height and applies the rotation needed, if any. */
    private Node<K, V> rebalance(Node<K, V> node) {
        updateHeight(node);
        int balance = balanceFactor(node);
        if (balance > 1) {
            if (balanceFactor(node.left) < 0) {
                node.left = rotateLeft(node.left);       // Left-Right case
            }
            return rotateRight(node);                    // Left-Left case
        }
        if (balance < -1) {
            if (balanceFactor(node.right) > 0) {
                node.right = rotateRight(node.right);    // Right-Left case
            }
            return rotateLeft(node);                     // Right-Right case
        }
        return node;
    }

    private Node<K, V> rotateRight(Node<K, V> node) {
        Node<K, V> newRoot = node.left;
        node.left = newRoot.right;
        newRoot.right = node;
        updateHeight(node);
        updateHeight(newRoot);
        return newRoot;
    }

    private Node<K, V> rotateLeft(Node<K, V> node) {
        Node<K, V> newRoot = node.right;
        node.right = newRoot.left;
        newRoot.left = node;
        updateHeight(node);
        updateHeight(newRoot);
        return newRoot;
    }

    private void forEachInOrder(Node<K, V> node, Consumer<V> action) {
        if (node == null) {
            return;
        }
        forEachInOrder(node.left, action);
        action.accept(node.value);
        forEachInOrder(node.right, action);
    }

    private int height(Node<K, V> node) {
        return node == null ? 0 : node.height;
    }

    private void updateHeight(Node<K, V> node) {
        node.height = 1 + Math.max(height(node.left), height(node.right));
    }

    private int balanceFactor(Node<K, V> node) {
        return height(node.left) - height(node.right);
    }

    private void requireKey(K key) {
        if (key == null) {
            throw new IllegalArgumentException("key must not be null");
        }
    }
}
