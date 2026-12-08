#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostreambuf_iterator<char> it(os);
    std::ostreambuf_iterator<char>& ref = ++it;
    ref = 't';
    assert(os.str() == "t");
    return 0;
}
