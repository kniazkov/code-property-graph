#include <cassert>

struct T { int x; T() : x(1) {} };

int main() {
    T t;
    assert(t.x == 1);
    return 0;
}
