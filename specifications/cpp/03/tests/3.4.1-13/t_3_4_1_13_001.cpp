#include <cassert>

int guarded(int value) try {
    if (value < 0) throw value;
    return value;
} catch (int caught) {
    return caught;
}

int main() {
    assert(guarded(5) == 5);
    assert(guarded(-3) == -3);
    return 0;
}
