#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::scientific(os);
    return ((os.flags() & std::ios_base::floatfield) == std::ios_base::scientific) ? 0 : 1;
}
