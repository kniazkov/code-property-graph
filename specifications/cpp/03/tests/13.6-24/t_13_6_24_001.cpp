#include <cassert>

int main() {
    int a = 1;
    double b = 2.5;
    double c = true ? a : b;
    assert(c == 1.0);
    return 0;
}
