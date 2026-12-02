#include <cassert>

struct Widget {
    int value;
    mutable int cache;
};

int main() {
    const Widget w = { 1, 2 };
    assert(w.value == 1);
    w.cache = 3;
    assert(w.cache == 3);
    return 0;
}
