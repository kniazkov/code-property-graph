#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream a("x");
    std::istringstream b("y");
    std::istreambuf_iterator<char> ia(a);
    std::istreambuf_iterator<char> ib(b);
    assert(ia.equal(ib));
    std::istreambuf_iterator<char> e;
    assert(!ia.equal(e));
    return 0;
}
