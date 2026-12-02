#include <cassert>

struct Box {
    int value;
    Box(int v) : value(v) { }
};

int main() {
    Box b = Box(3);
    assert(b.value == 3);
    return 0;
}
