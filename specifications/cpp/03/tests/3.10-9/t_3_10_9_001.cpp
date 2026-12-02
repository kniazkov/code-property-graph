#include <cassert>

struct Box {
    int value;
};

int main() {
    const Box b = { 1 };
    assert(b.value == 1);
    return 0;
}
