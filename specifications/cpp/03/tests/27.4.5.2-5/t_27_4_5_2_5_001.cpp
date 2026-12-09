#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::right(os);
    return ((os.flags() & std::ios_base::adjustfield) == std::ios_base::right) ? 0 : 1;
}
