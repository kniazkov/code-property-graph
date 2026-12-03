#include <cassert>

int main() {
    int x = 1;
    int y = 2;
    int* p = &x;
    int* q = &y;
    int* r = true ? p : q;
    assert(*r == 1);
    return 0;
}
