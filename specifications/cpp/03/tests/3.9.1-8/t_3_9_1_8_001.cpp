#include <cassert>

int main() {
    assert(sizeof(float) <= sizeof(double));
    assert(sizeof(double) <= sizeof(long double));
    return 0;
}
