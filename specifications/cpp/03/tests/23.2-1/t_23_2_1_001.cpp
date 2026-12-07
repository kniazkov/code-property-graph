#include <cassert>
#include <deque>
#include <list>
#include <queue>
#include <stack>
#include <vector>

int main() {
    std::deque<int> d;
    std::list<int> l;
    std::queue<int> q;
    std::stack<int> s;
    std::vector<int> v;
    assert(d.empty() && l.empty() && q.empty() && s.empty() && v.empty());
    return 0;
}
