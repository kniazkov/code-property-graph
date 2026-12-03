#include <cassert>

struct X {
    operator int() const { return 1; }
};

int main() {
    X x;
    int i = x;
    assert(i == 1);
    return 0;
}
