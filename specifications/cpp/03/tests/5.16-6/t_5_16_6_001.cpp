#include <cassert>

int main() {
    int x = 5;
    int* p = &x;
    const int* q = &x;
    const int* r = true ? p : q;
    assert(r == &x);
    return 0;
}
