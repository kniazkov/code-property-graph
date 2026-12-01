#include <cassert>

int main() {
    int value = 0;
    for (int i = 0; i < 3; ++i) {
        value += i;
    }
    assert(value == 3);
    return 0;
}
