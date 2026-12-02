#include <cassert>

int main() {
    int zero = 0;
    int nonzero = 5;
    assert(!static_cast<bool>(zero));
    assert(static_cast<bool>(nonzero));
    int* empty = 0;
    assert(!static_cast<bool>(empty));
    return 0;
}
