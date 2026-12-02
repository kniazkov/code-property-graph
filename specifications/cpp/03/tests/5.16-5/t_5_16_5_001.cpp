#include <cassert>

int main() {
    double r = true ? 3 : 2.5;
    assert(r == 3.0);
    return 0;
}
