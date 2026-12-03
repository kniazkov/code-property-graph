#include <cassert>

int main() {
    int x = 1;
    int y = 2;
    int* p = &x;
    int* q = &y;
    p = q;
    assert(*p == 2);
    return 0;
}
