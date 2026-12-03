#include <cassert>

int main() {
    int x = 1;
    int* p = &x;
    assert(+p == p);
    return 0;
}
