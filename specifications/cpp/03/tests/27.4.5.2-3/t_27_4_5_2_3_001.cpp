#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::left(os);
    return ((os.flags() & std::ios_base::adjustfield) == std::ios_base::left) ? 0 : 1;
}
