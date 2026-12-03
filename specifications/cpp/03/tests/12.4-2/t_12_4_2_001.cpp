#include <cassert>

int count = 0;
struct C {
    ~C() { ++count; }
};

int main() {
    { const C c; (void)c; }
    assert(count == 1);
    return 0;
}
