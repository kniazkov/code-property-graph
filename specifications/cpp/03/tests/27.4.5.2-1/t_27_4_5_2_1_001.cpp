#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::internal(os);
    return ((os.flags() & std::ios_base::adjustfield) == std::ios_base::internal) ? 0 : 1;
}
