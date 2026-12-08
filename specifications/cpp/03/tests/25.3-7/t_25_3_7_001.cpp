#include <cassert>

int main() {
    int a = 2, b = 2;
    bool equiv = !(a < b) && !(b < a);
    assert(equiv);
    return 0;
}
