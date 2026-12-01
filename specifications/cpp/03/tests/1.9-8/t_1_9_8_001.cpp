#include <cassert>

int inner() { return 2; }

int outer() {
    int value = inner();
    return value + 1;
}

int main() {
    assert(outer() == 3);
    return 0;
}
