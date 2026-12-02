#include <cassert>

struct Guard {
    int* flag;
    ~Guard() { *flag = 1; }
};

int main() {
    int flag = 0;
    {
        Guard g;
        g.flag = &flag;
    }
    assert(flag == 1);
    return 0;
}
