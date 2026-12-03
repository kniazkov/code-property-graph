#include <cassert>

void f(int x = 5) { (void)x; }

int main() {
    f();
    f(3);
    return 0;
}
