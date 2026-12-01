#include <cassert>

struct Empty {};

struct Derived : Empty {
    int value;
};

int main() {
    Derived object;
    assert(sizeof(object) > 0);
    assert(sizeof(Empty) >= 1);
    return 0;
}
