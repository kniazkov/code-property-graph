#include <cassert>

int main() {
    int x = 1;
    int* p = &x;
    int* (&r) = p;
    assert(*r == 1);
    return 0;
}
