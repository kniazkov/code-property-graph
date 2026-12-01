#include <cassert>

struct Guard {
    int* value;
    explicit Guard(int* p) : value(p) { *value = 1; }
    ~Guard() { *value = 2; }
};

int main() {
    int state = 0;
    {
        Guard guard(&state);
        assert(state == 1);
    }
    assert(state == 2);
    return 0;
}
