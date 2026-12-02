#include <cassert>

struct Node {
    struct Node* next;
};

int main() {
    Node n;
    n.next = &n;
    assert(n.next == &n);
    return 0;
}
