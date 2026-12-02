#include <cassert>

struct T { T() {} };

int main() {
    T(a);
    (void)a;
    assert(sizeof(a) == sizeof(T));
    return 0;
}
