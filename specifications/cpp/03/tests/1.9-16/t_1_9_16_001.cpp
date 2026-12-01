#include <cassert>

int state = 0;

int set(int value) {
    state = value;
    return value;
}

int main() {
    int result = set(3);
    assert(result == 3);
    assert(state == 3);
    return 0;
}
