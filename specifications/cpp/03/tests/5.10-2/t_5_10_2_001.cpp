#include <cassert>

struct Base {
    int read() { return 1; }
};

int main() {
    int (Base::*first)() = &Base::read;
    int (Base::*second)() = &Base::read;
    assert(first == second);
    return 0;
}
