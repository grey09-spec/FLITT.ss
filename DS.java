import java.util.*;

public class DS {

    public static class DoublyLinkedList {
        public static class Node {
            public Models.Track data;
            public Node prev, next;
            Node(Models.Track d) { data = d; }
        }
        public Node head, tail, current;
        public int size;

        public void clear() { head = tail = current = null; size = 0; }

        public void insertAtHead(Models.Track t) {
            Node n = new Node(t);
            if (head == null) head = tail = n;
            else { n.next = head; head.prev = n; head = n; }
            size++;
        }

        public void insertAtTail(Models.Track t) {
            Node n = new Node(t);
            if (tail == null) head = tail = n;
            else { tail.next = n; n.prev = tail; tail = n; }
            size++;
        }

        public void insertAtPosition(int idx, Models.Track t) {
            if (idx <= 0) { insertAtHead(t); return; }
            if (idx >= size) { insertAtTail(t); return; }
            Node c = head;
            for (int i = 0; i < idx; i++) c = c.next;
            Node n = new Node(t);
            n.prev = c.prev; n.next = c;
            c.prev.next = n; c.prev = n;
            size++;
        }

        public Models.Track deleteByTitle(String title) {
            for (Node c = head; c != null; c = c.next) {
                if (c.data.title.equalsIgnoreCase(title)) {
                    unlink(c);
                    return c.data;
                }
            }
            return null;
        }

        public boolean removeTrack(Models.Track target) {
            if (target == null) return false;
            boolean removed = false;
            Node c = head;
            while (c != null) {
                Node next = c.next;
                if (sameTrack(c.data, target)) {
                    unlink(c);
                    removed = true;
                }
                c = next;
            }
            return removed;
        }

        private void unlink(Node c) {
            if (c == head) head = c.next;
            if (c == tail) tail = c.prev;
            if (c.prev != null) c.prev.next = c.next;
            if (c.next != null) c.next.prev = c.prev;
            if (c == current) current = c.next != null ? c.next : head;
            size--;
        }

        public Node search(String title) {
            for (Node c = head; c != null; c = c.next)
                if (c.data.title.equalsIgnoreCase(title)) return c;
            return null;
        }

        public Models.Track moveNext() {
            current = (current != null && current.next != null) ? current.next : head;
            return current != null ? current.data : null;
        }

        public Models.Track movePrev() {
            current = (current != null && current.prev != null) ? current.prev : tail;
            return current != null ? current.data : null;
        }

        public void shuffle() {
            if (size <= 1) return;
            Models.Track[] arr = toArray();
            Random r = new Random();
            for (int i = arr.length - 1; i > 0; i--) {
                int j = r.nextInt(i + 1);
                Models.Track tmp = arr[i]; arr[i] = arr[j]; arr[j] = tmp;
            }
            Models.Track active = current != null ? current.data : null;
            clear();
            for (Models.Track t : arr) insertAtTail(t);
            if (active != null) current = search(active.title);
        }

        public Models.Track[] toArray() {
            Models.Track[] out = new Models.Track[size];
            int i = 0;
            for (Node c = head; c != null && i < size; c = c.next) out[i++] = c.data;
            return out;
        }

        public Models.Track[] upcomingFromCurrent() {
            if (current == null || current.next == null) return new Models.Track[0];
            int n = 0;
            for (Node c = current.next; c != null; c = c.next) n++;
            Models.Track[] out = new Models.Track[n];
            int i = 0;
            for (Node c = current.next; c != null; c = c.next) out[i++] = c.data;
            return out;
        }
        public Models.Track removeUpcomingAt(int offset) {
            if (current == null || offset < 0) return null;
            Node c = current.next;
            for (int i = 0; i < offset && c != null; i++) c = c.next;
            if (c == null) return null;
            unlink(c);
            return c.data;
        }

        public boolean moveUpcoming(int fromOffset, int toOffset) {
            if (current == null || fromOffset < 0 || toOffset < 0 || fromOffset == toOffset) return false;
            Node fromNode = current.next;
            for (int i = 0; i < fromOffset && fromNode != null; i++) fromNode = fromNode.next;
            if (fromNode == null) return false;

            int upcomingCount = 0;
            for (Node c = current.next; c != null; c = c.next) upcomingCount++;
            if (toOffset >= upcomingCount) return false;

            if (fromNode.prev != null) fromNode.prev.next = fromNode.next;
            if (fromNode.next != null) fromNode.next.prev = fromNode.prev;
            if (fromNode == tail) tail = fromNode.prev;
            fromNode.prev = null;
            fromNode.next = null;

            Node prevNode = current;
            for (int i = 0; i < toOffset && prevNode.next != null; i++) prevNode = prevNode.next;

            Node nextNode = prevNode.next;
            prevNode.next = fromNode;
            fromNode.prev = prevNode;
            fromNode.next = nextNode;
            if (nextNode != null) nextNode.prev = fromNode;
            else tail = fromNode;
            return true;
        }
    }

    public static class TrackQueue {
        private static class Node {
            Models.Track data;
            Node next;
            Node(Models.Track d) { data = d; }
        }

        private Node front, rear;
        private int count;
        private final int capacity;

        public TrackQueue(int cap) { capacity = cap; }
        public boolean isEmpty() { return count == 0; }
        public boolean isFull() { return false; } // Allow unlimited queue size
        public int size() { return count; }

        public boolean enqueue(Models.Track t) {
            if (isFull()) return false;
            Node n = new Node(t);
            if (rear == null) front = rear = n;
            else { rear.next = n; rear = n; }
            count++;
            return true;
        }

        public Models.Track dequeue() {
            if (isEmpty()) return null;
            Models.Track t = front.data;
            front = front.next;
            if (front == null) rear = null;
            count--;
            return t;
        }

        public Models.Track peek() { return isEmpty() ? null : front.data; }
        public void clear() { front = rear = null; count = 0; }

        public boolean removeTrack(Models.Track target) {
            if (target == null || isEmpty()) return false;
            boolean removed = false;
            Node prev = null, cur = front;
            while (cur != null) {
                if (sameTrack(cur.data, target)) {
                    unlink(prev, cur);
                    cur = (prev == null) ? front : prev.next;
                    removed = true;
                } else {
                    prev = cur;
                    cur = cur.next;
                }
            }
            return removed;
        }

        public Models.Track removeAt(int index) {
            if (index < 0 || index >= count) return null;
            Node prev = null, cur = front;
            for (int i = 0; i < index; i++) {
                prev = cur;
                cur = cur.next;
            }
            unlink(prev, cur);
            return cur.data;
        }

        private void unlink(Node prev, Node cur) {
            if (prev == null) front = cur.next;
            else prev.next = cur.next;
            if (cur == rear) rear = prev;
            count--;
        }

        public boolean move(int fromIdx, int toIdx) {
            if (fromIdx < 0 || fromIdx >= count || toIdx < 0 || toIdx >= count || fromIdx == toIdx) return false;
            Node prevFrom = null, fromNode = front;
            for (int i = 0; i < fromIdx; i++) {
                prevFrom = fromNode;
                fromNode = fromNode.next;
            }
            unlink(prevFrom, fromNode);
            fromNode.next = null;

            if (toIdx == 0) {
                fromNode.next = front;
                front = fromNode;
                if (rear == null) rear = fromNode;
            } else {
                Node prevTo = front;
                for (int i = 0; i < toIdx - 1; i++) prevTo = prevTo.next;
                fromNode.next = prevTo.next;
                prevTo.next = fromNode;
                if (prevTo == rear) rear = fromNode;
            }
            count++;
            return true;
        }

        public Models.Track[] toArray() {
            Models.Track[] out = new Models.Track[count];
            int i = 0;
            for (Node c = front; c != null; c = c.next) out[i++] = c.data;
            return out;
        }
    }

    public static class HistoryStack {
        private final Models.Track[] arr;
        private int top = -1;

        public HistoryStack(int cap) { arr = new Models.Track[cap]; }
        public boolean isEmpty() { return top == -1; }
        public boolean isFull() { return top == arr.length - 1; }
        public int size() { return top + 1; }

        public void push(Models.Track t) {
            if (isFull()) {
                System.arraycopy(arr, 1, arr, 0, arr.length - 1);
                arr[top] = t;
            } else arr[++top] = t;
        }

        public Models.Track pop() {
            if (isEmpty()) return null;
            Models.Track t = arr[top];
            arr[top--] = null;
            return t;
        }

        public Models.Track peek() { return isEmpty() ? null : arr[top]; }

        public boolean removeTrack(Models.Track target) {
            if (target == null || isEmpty()) return false;
            int write = 0;
            boolean removed = false;
            for (int i = 0; i <= top; i++) {
                if (sameTrack(arr[i], target)) removed = true;
                else arr[write++] = arr[i];
            }
            for (int i = write; i <= top; i++) arr[i] = null;
            top = write - 1;
            return removed;
        }

        public Models.Track[] toArrayTopFirst() {
            Models.Track[] out = new Models.Track[size()];
            for (int i = 0; i < out.length; i++) out[i] = arr[top - i];
            return out;
        }
    }

    public static class DynamicTrackArray {
        private Models.Track[] data;
        private int size;

        public DynamicTrackArray(int cap) { data = new Models.Track[cap]; }
        public int size() { return size; }

        private void resize() {
            Models.Track[] next = new Models.Track[data.length * 2];
            System.arraycopy(data, 0, next, 0, size);
            data = next;
        }

        public void add(Models.Track t) {
            if (size == data.length) resize();
            data[size++] = t;
        }

        public void insertAt(int idx, Models.Track t) {
            if (idx < 0 || idx > size) return;
            if (size == data.length) resize();
            System.arraycopy(data, idx, data, idx + 1, size - idx);
            data[idx] = t;
            size++;
        }

        public Models.Track deleteAt(int idx) {
            if (idx < 0 || idx >= size) return null;
            Models.Track rem = data[idx];
            System.arraycopy(data, idx + 1, data, idx, size - idx - 1);
            data[--size] = null;
            return rem;
        }

        public boolean contains(Models.Track target) {
            if (target == null) return false;
            for (int i = 0; i < size; i++) {
                if (sameTrack(data[i], target)) return true;
            }
            return false;
        }

        public boolean removeTrack(Models.Track target) {
            if (target == null) return false;
            boolean removed = false;
            for (int i = size - 1; i >= 0; i--) {
                if (sameTrack(data[i], target)) {
                    deleteAt(i);
                    removed = true;
                }
            }
            return removed;
        }

        public void clear() {
            for (int i = 0; i < size; i++) data[i] = null;
            size = 0;
        }

        public Models.Track get(int idx) { return (idx >= 0 && idx < size) ? data[idx] : null; }
    }

    public static class TrackTrie {
        static class Node {
            Node[] ch = new Node[128];
            boolean end;
            DynamicTrackArray refs;
        }
        private final Node root = new Node();

        public void insert(Models.Track t) {
            if (t == null || t.title == null) return;
            for (String key : extractKeys(t)) {
                insertKey(key, t);
            }
        }

        private void insertKey(String key, Models.Track t) {
            if (key == null || key.isEmpty()) return;
            Node c = root;
            for (char ch : key.toCharArray()) {
                if (ch >= 128) continue;
                if (c.ch[ch] == null) c.ch[ch] = new Node();
                c = c.ch[ch];
            }
            c.end = true;
            if (c.refs == null) c.refs = new DynamicTrackArray(2);
            if (!c.refs.contains(t)) c.refs.add(t);
        }

        public void delete(Models.Track t) {
            if (t == null) return;
            for (String key : extractKeys(t)) {
                deleteKey(root, key, 0, t);
            }
        }

        public void delete(String title) {
            if (title == null) return;
            deleteKey(root, title.toLowerCase().trim(), 0, null);
        }

        private boolean deleteKey(Node c, String k, int d, Models.Track target) {
            if (c == null) return false;
            if (d == k.length()) {
                if (c.refs != null) {
                    if (target == null) c.refs.clear();
                    else c.refs.removeTrack(target);
                    if (c.refs.size() == 0) {
                        c.end = false;
                        c.refs = null;
                    }
                }
                return !c.end && empty(c);
            }
            char ch = k.charAt(d);
            if (ch >= 128) return deleteKey(c, k, d + 1, target);
            if (deleteKey(c.ch[ch], k, d + 1, target)) {
                c.ch[ch] = null;
                return !c.end && empty(c);
            }
            return false;
        }

        private Set<String> extractKeys(Models.Track t) {
            Set<String> keys = new LinkedHashSet<>();
            addTextAndTokens(keys, t.title);
            addTextAndTokens(keys, t.artist);
            addTextAndTokens(keys, t.genre);
            if (t.isCustom) keys.add("uploaded");
            return keys;
        }

        private void addTextAndTokens(Set<String> keys, String raw) {
            if (raw == null) return;
            String norm = raw.toLowerCase().trim();
            if (!norm.isEmpty()) {
                keys.add(norm);
                for (String tok : norm.split("[^a-z0-9]+")) {
                    if (!tok.isEmpty()) keys.add(tok);
                }
            }
        }

        private boolean empty(Node n) {
            for (Node x : n.ch) if (x != null) return false;
            return true;
        }

        public DynamicTrackArray autocomplete(String prefix) {
            DynamicTrackArray out = new DynamicTrackArray(8);
            Node c = root;
            String norm = prefix == null ? "" : prefix.toLowerCase().trim();
            for (char ch : norm.toCharArray()) {
                if (ch >= 128) continue;
                if (c.ch[ch] == null) return out;
                c = c.ch[ch];
            }
            collect(c, out);
            return out;
        }

        private void collect(Node n, DynamicTrackArray out) {
            if (n == null) return;
            if (n.end && n.refs != null) {
                for (int i = 0; i < n.refs.size(); i++) {
                    Models.Track tr = n.refs.get(i);
                    if (tr != null && !out.contains(tr)) out.add(tr);
                }
            }
            for (Node x : n.ch) if (x != null) collect(x, out);
        }
    }

    private static boolean sameTrack(Models.Track a, Models.Track b) {
        if (a == b) return true;
        return a != null && b != null && a.id != null && a.id.equals(b.id);
    }
}