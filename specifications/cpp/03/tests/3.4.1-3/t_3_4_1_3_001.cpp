#include <cassert>

struct F {
    int operator()(int x) const { return x; }
};

F f;

int main() {
    assert(f(3) == 3);
    return 0;
}
