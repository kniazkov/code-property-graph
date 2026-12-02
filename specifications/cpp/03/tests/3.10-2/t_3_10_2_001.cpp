#include <cassert>

struct Box {
    int value;
};

Box make() {
    Box b;
    b.value = 1;
    return b;
}

int main() {
    Box b = make();
    assert(b.value == 1);
    return 0;
}
