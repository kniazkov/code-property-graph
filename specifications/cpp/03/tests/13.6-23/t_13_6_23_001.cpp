#include <cassert>

int main() {
    assert(!false);
    assert(true && true);
    assert(false || true);
    return 0;
}
