#include <cassert>

int main() {
    int x = 0;
    switch (1) {
    case 1: x += 1;
    case 2: x += 2;
    }
    assert(x == 3);
    return 0;
}
