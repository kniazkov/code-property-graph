#include <cassert>

int main() {
    int a = 1;
    int& b = a;
    b = 5;
    assert(a == 5);
    return 0;
}
