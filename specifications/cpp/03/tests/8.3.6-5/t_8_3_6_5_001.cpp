#include <cassert>

int f(int);
int a = 1;
int g(int x = f(a)) { return x; }
int f(int x) { return x + 1; }

int main() {
    assert(g() == 2);
    return 0;
}
