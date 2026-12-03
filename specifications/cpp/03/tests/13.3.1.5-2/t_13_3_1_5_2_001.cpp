#include <cassert>

struct S { operator int() const { return 5; } };

int main() {
    S s;
    int i = s;
    assert(i == 5);
    return 0;
}
