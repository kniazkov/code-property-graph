#include <cassert>

int main() {
    int zero = 0;
    int nonzero = 5;
    assert(!zero);
    assert(!(!nonzero));
    return 0;
}
