#include <cassert>

struct Tracked {
    int value;
    Tracked() : value(1) { }
};

int main() {
    Tracked t;
    assert(t.value == 1);
    return 0;
}
