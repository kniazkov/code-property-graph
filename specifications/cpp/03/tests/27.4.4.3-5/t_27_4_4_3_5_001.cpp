#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.exceptions(std::ios_base::failbit);
    try {
        os.clear(std::ios_base::failbit);
        return 1;
    } catch (const std::ios_base::failure&) {
        return 0;
    }
}
