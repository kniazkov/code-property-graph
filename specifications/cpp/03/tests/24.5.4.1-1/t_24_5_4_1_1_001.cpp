#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    assert(os.rdbuf() != 0);
    std::ostreambuf_iterator<char> it(os);
    *it = 'x';
    assert(os.str() == "x");
    return 0;
}
