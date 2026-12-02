#include <cassert>

inline int f() { return 1; }

int main() {
    assert(f() == 1);
    return 0;
}
