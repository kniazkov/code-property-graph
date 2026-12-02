#include <cassert>

struct Node;

Node* global;

struct Node {
    int value;
};

int main() {
    Node n;
    n.value = 1;
    global = &n;
    assert(global->value == 1);
    return 0;
}
