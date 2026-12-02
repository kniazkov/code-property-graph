#include <cassert>

int counter = 0;

int bump() {
    return ++counter;
}

int main() {
    assert(bump() == 1);
    return 0;
}
