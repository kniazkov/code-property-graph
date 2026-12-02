#include <cassert>

struct X {
    int value;
};

struct Y {
    int other;
};

int main() {
    int X::* source = &X::value;
    int Y::* target = reinterpret_cast<int Y::*>(source);
    assert(target != 0);
    return 0;
}
