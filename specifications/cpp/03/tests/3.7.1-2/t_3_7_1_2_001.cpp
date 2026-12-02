#include <cassert>

int touched = 0;

struct Touch {
    Touch() { ++touched; }
};

Touch global;

int main() {
    assert(touched == 1);
    return 0;
}
