#include <cassert>

int produce() { return 4; }

int main() {
    int value = produce();
    assert(value == 4);
    return 0;
}
