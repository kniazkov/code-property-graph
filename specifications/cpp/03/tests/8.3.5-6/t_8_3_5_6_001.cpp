#include <cassert>

int (*f())[3] {
    static int a[3] = {1, 2, 3};
    return &a;
}

int main() {
    assert((*f())[1] == 2);
    return 0;
}
