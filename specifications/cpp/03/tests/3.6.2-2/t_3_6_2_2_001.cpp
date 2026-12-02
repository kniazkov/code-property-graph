#include <cassert>

inline int one() { return 1; }

double d1 = one();

int main() {
    assert(d1 == 1.0);
    return 0;
}
