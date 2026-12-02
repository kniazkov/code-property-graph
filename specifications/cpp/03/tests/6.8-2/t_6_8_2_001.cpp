#include <cassert>

struct T {
    T() {}
    T(int) {}
};

int main() {
    T(a);
    T(b) = 7;
    (void)a;
    (void)b;
    assert(sizeof(a) == sizeof(T));
    return 0;
}
