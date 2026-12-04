#include <cassert>

int main() {
    char a[3] = { 'a', 'b', 'c' };
    char* p = a;
    assert(p[0] == 'a');
    assert(p[2] == 'c');
    return 0;
}
