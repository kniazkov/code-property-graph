#include <cassert>
#include <memory>

int main() {
    int* raw = new int(4);
    std::auto_ptr<int> p(raw);
    assert(p.get() == raw);
    return 0;
}
