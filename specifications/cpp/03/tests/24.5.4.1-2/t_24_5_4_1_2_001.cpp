#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostreambuf_iterator<char> it(os);
    *it = 'y';
    assert(os.str() == "y");
    return 0;
}
