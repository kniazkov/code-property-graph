#include <cassert>

struct T {
    int v;
    T() : v(0) { }
};

int main() {
    T t = T();
    assert(t.v == 0);
    return 0;
}
