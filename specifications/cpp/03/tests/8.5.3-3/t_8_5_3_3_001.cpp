#include <cassert>

int i = 5;
extern int& r;
int& r = i;

int main() {
    assert(r == 5);
    return 0;
}
