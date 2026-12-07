#include <cassert>
#include <memory>

int main() {
    std::auto_ptr<int> p(new int(4));
    int* released = p.release();
    assert(p.get() == 0);
    delete released;
    return 0;
}
