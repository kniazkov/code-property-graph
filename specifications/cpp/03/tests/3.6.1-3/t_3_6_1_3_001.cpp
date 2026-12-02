#include <cassert>

struct Worker {
    int main() { return 1; }
};

int main() {
    Worker w;
    assert(w.main() == 1);
    return 0;
}
