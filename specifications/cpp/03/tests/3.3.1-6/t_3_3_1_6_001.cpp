#include <cassert>

struct Node {
    Node* next;
    Node* prev;
};

int main() {
    Node n;
    n.next = &n;
    n.prev = &n;
    assert(n.next == &n);
    assert(n.prev == &n);
    return 0;
}
