#include <cassert>

int next() {
    static int value = 0;
    return ++value;
}

int main() {
    assert(next() == 1);
    assert(next() == 2);
    return 0;
}
