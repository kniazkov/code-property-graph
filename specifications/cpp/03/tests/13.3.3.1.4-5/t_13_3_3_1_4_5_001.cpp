#include <cassert>

int f(const int&) { return 1; }
int f(int&) { return 2; }

int main() {
    int a = 1;
    assert(f(a) == 2);
    return 0;
}
